#!/usr/bin/env python3
"""Single-terminal launcher for the local three-UE Ubuntu lab."""
import argparse,fcntl,json,os,signal,socket,subprocess as sp,sys,tempfile,time
from pathlib import Path
import urllib.request as http
import xml.etree.ElementTree as ET

home=Path.home()
project=home/'5g-mgmt'
sim=home/'UERANSIM'
launcher=project/'netconf-lab.sh'
helper=project/'ue-monitor-working-backup/probe.py'
startup=project/'netconf-config/persistent/amf.xml'
sock=Path('/tmp/ncxserver.sock')
probe=Path('/run/5g-ue-probe-%d.sock'%os.getuid())
units=['mongod']+['open5gs-'+x+'d' for x in 'nrf scp udr udm ausf pcf nssf bsf upf smf amf'.split()]+['snmpd']
configs={'gnb':'open5gs-gnb.yaml','ue1':'open5gs-ue.yaml','ue2':'open5gs-ue2.yaml','ue3':'open5gs-ue3.yaml'}
children={}
class NoForward(http.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):return None
client=http.build_opener(http.ProxyHandler({}),NoForward())
def command(*args):
    try:
        r=sp.run(args,capture_output=True,text=True,timeout=6)
        return r.stdout.strip() if r.returncode==0 else ''
    except (OSError,sp.TimeoutExpired):return ''
def inactive():
    return [u for u in units if command('systemctl','is-active',u+'.service')!='active']
def listen(port):
    try:
        with socket.create_connection(('127.0.0.1',port),1):return True
    except OSError:return False
def get(path,timeout=15):
    try:
        key=(home/'.config/5g-mgmt/reader.key').read_text().strip()
        req=http.Request('http://127.0.0.1:8080'+path,headers={'X-Lab-Reader':key})
        with client.open(req,timeout=timeout) as r:
            data=json.load(r)
            return data if isinstance(data,dict) else {}
    except (OSError,ValueError):return {}
def processes():
    found=set()
    for line in command('ps','-eo','comm=,args=').splitlines():
        words=line.split()
        if not words:continue
        if words[0]=='netconfd':found.add('netconf')
        if words[0]=='java' and 'NfMgmtServiceApplication' in line:found.add('app')
        if words[0] in ('nr-gnb','nr-ue'):
            names=[k for k,v in configs.items() if v in [Path(w).name for w in words[1:]]]
            if not names:found.add('unknown-radio')
            found.update(names)
    return found
def counts(m):
    return tuple(m.get(group,{}).get(key) for group,key in
        [('amf','gnbs'),('amf','registeredSubscribers'),('smf','activeSessions'),('upf','activeSessions')])
def report():
    missing=inactive()
    print('Required system services:',', '.join(missing)+' inactive or missing' if missing else 'active')
    print('Processes:',', '.join(sorted(processes())) or 'none detected')
    print('SSH 2222:',listen(2222),' NETCONF socket:',sock.is_socket(),' ogstun:',Path('/sys/class/net/ogstun').exists())
    print('IPv4 forwarding:',Path('/proc/sys/net/ipv4/ip_forward').read_text().strip())
    if not listen(8080):
        print('Dashboard offline');return False
    m=get('/api/monitoring/metrics')
    if 'amf' not in m:
        print('Monitoring API unavailable on port 8080');return False
    c=counts(m)
    print('gNB / registered / SMF / UPF:',*c)
    ue=get('/api/monitoring/ues',22)
    rows=ue.get('rows',[])
    for r in rows:print('UE',r.get('id'),r.get('ip'),r.get('rm'),r.get('cm'),r.get('state'))
    print('Optional ping helper:',ue.get('helper','unknown'),'(no ping sent)')
    n=get('/api/netconf/amf',40)
    a=n.get('running')
    rest=get('/restconf/data/open5gs-management:core/amf',40).get('open5gs-management:amf')
    try:
        xml=ET.parse(startup).find('{urn:yashwanth:open5gs-management}core/{*}amf')
        disk=dict(port=int(xml.findtext('{*}port')),address=xml.findtext('{*}address'),enabled=xml.findtext('{*}enabled') in ('1','true'))
    except (AttributeError,OSError,ET.ParseError,TypeError,ValueError):disk=None
    match=bool(a and a==rest==disk)
    print('NETCONF / RESTCONF / saved AMF:', 'match' if match else 'unavailable or different',' | port:',(a or {}).get('port'),' | writable:',n.get('writable'))
    ok=not missing and match and c==(1,3,3,3) and {r['id'] for r in rows if r.get('rm')=='RM-REGISTERED' and r.get('state')=='PS-ACTIVE'}=={'001','002','003'}
    print('Lab checks passed.' if ok else 'Check incomplete or unexpected counts.','http://127.0.0.1:8080')
    return ok
def launch(name,args,cwd):
    print('Starting',name,flush=True)
    with (logs/(name+'.log')).open('a') as output:
        children[name]=sp.Popen(args,cwd=cwd,stdout=output,stderr=sp.STDOUT,stdin=sp.DEVNULL)
def wait_for(test,seconds,label):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        for key,proc in children.items():
            if proc.poll() is not None:raise RuntimeError(key+' exited. Inspect '+str(logs/(key+'.log')))
        if test():return
        time.sleep(1)
    raise RuntimeError('Timed out waiting for '+label)
def start(args):
    running=processes()
    if 'unknown-radio' in running:raise RuntimeError('Unrecognized radio configuration. Check existing nr-ue/nr-gnb processes.')
    if not launcher.is_file() or not startup.is_file():raise RuntimeError('Missing netconf-lab.sh or persistent AMF file. No replacement created.')
    if not listen(2222):raise RuntimeError('Local SSH listener on port 2222 is unavailable.')
    if listen(8080):
        if 'amf' not in get('/api/monitoring/metrics'):raise RuntimeError('Port 8080 is busy or the dashboard is starting.')
        running.add('app')
    if 'netconf' in running and not sock.is_socket():raise RuntimeError('Existing netconfd has no expected socket.')
    for k,f in configs.items():
        if not (sim/'config'/f).is_file() or not os.access(sim/'build'/('nr-gnb' if k=='gnb' else 'nr-ue'),os.X_OK):
            raise RuntimeError('Missing UERANSIM binary or '+f)
    need=inactive()
    opt=args.probe and not probe.exists()
    if opt and not helper.is_file():raise RuntimeError('Missing '+str(helper))
    if need or set(configs)-running or opt:
        sp.run(['sudo','-v'],check=True)
    if need:
        print('Starting inactive services:',*need)
        sp.run(['sudo','-n','systemctl','start',*[u+'.service' for u in need]],check=True)
    if 'netconf' not in running:
        launch('netconf',['bash',str(launcher),'server'],project)
        wait_for(lambda:sock.is_socket() and 'netconf' in processes(),20,'NETCONF')
    if 'app' not in running:
        print('Type your local NETCONF SSH password now and press Enter (hidden).',flush=True)
        launch('app',['bash',str(launcher),'app-write' if args.write else 'app'],project)
    else:print('Using existing dashboard and its current write mode.')
    wait_for(lambda:'amf' in get('/api/monitoring/metrics',12),150,'Spring Boot')
    if not Path('/sys/class/net/ogstun').exists():raise RuntimeError('ogstun missing. Check the UPF before starting UEs.')
    for k,f in configs.items():
        if k not in processes():
            exe='./build/nr-gnb' if k=='gnb' else './build/nr-ue'
            launch(k,['sudo','-n',exe,'-c','./config/'+f],sim)
            time.sleep(2)
        if k=='gnb':
            wait_for(lambda:(counts(get('/api/monitoring/metrics'))[0] or 0)>=1,45,'gNB association')
    if opt and not probe.exists():
        launch('probe',['sudo','-n','/usr/bin/python3','-I',str(helper)],project)
        time.sleep(1)
    for _ in range(10):
        if counts(get('/api/monitoring/metrics'))==(1,3,3,3):break
        time.sleep(2)
    report()
import re,struct
control=project/'.ue-recovery.sock'
managed=set()
def active_ids():
    result=sp.run(['ps','-C','nr-ue','-o','args='],capture_output=True,text=True,timeout=3)
    if result.returncode not in (0,1) or result.stderr: raise RuntimeError('Cannot inspect UE processes')
    return [Path(l.split()[-1]).name for l in result.stdout.splitlines() if l.strip()]

def tunnel(id):
    return 'ueransim-999700000000'+id+'-internet-psi1'

def ping(id,host):
    name=tunnel(id)
    if not (Path('/run/netns')/name).exists():return None
    p=sp.run(['sudo','-n','/usr/sbin/ip','netns','exec',name,'/usr/bin/ping',
              '-n','-I','uesimtun0','-c','2','-W','1',host],
             capture_output=True,timeout=6)
    return {0:True,1:False}.get(p.returncode)

def failed(id):
    # Accept any reply as evidence of life, including partial loss.
    if ping(id,'10.45.0.1') is not False or ping(id,'8.8.8.8') is not False:return False
    return any(ping(other,'8.8.8.8') is True for other in ('001','002','003') if other!=id)

def recover(mode,id):
    if mode not in ('restart','recover') or id not in ('001','002','003'):
        raise RuntimeError('Invalid request')
    k='ue'+id[-1]
    f=configs[k]
    if k not in managed:raise RuntimeError('This launcher does not own UE '+id)
    p=children.get(k)
    alive=p is not None and p.poll() is None
    if active_ids().count(f)!=int(alive):raise RuntimeError('Process ownership unclear. Check ps -C nr-ue -o pid,args')
    if not (sim/'config'/f).is_file() or not os.access(sim/'build/nr-ue',os.X_OK):
        raise RuntimeError('Missing simulator or configuration')
    if sp.run(['sudo','-n','-v'],capture_output=True).returncode:
        print('UE '+id+' requested. Authenticate here within 20 seconds to continue.',flush=True)
        sp.run(['sudo','-v'],timeout=20,check=True)
    if mode=='recover' and (not alive or not failed(id)):
        return 'Skipped. Failure could not be confirmed or no healthy reference UE.'
    if alive:
        p.send_signal(signal.SIGINT)
        p.wait(timeout=8)
        children.pop(k,None)
    for _ in range(16):
        if f not in active_ids() and not (Path('/run/netns')/tunnel(id)).exists():break
        time.sleep(.5)
    else:raise RuntimeError('Old process or namespace remains. Inspect before retrying.')
    launch(k,['sudo','-n','./build/nr-ue','-c','./config/'+f],sim)
    for _ in range(15):
        time.sleep(1)
        if children[k].poll() is not None:raise RuntimeError('UE exited. Check '+k+'.log')
        if (Path('/run/netns')/tunnel(id)).exists():
            if ping(id,'8.8.8.8') is True:return 'Restarted and internet verified.'
            return 'Restarted. Internet unverified. Run Test internet.'
    raise RuntimeError('Tunnel unverified. Check '+k+'.log')

# Live port transition for the single-gNB lab.
import select, copy
LIVE_AMF=Path('/etc/open5gs/amf.yaml')
LIVE_GNB=sim/'config'/configs['gnb']
LIVE_KEYS=('gnb','ue1','ue2','ue3')
def require_live(ok,msg):
    if not ok:raise RuntimeError(msg)

def live_plan(data,kind,target):
    import yaml
    doc=yaml.safe_load(data)
    def endpoint(x):
        group=x['amf']['ngap']['server'] if kind=='amf' else x['amfConfigs']
        require_live(isinstance(group,list) and len(group)==1,'Expected exactly one endpoint')
        return group[0]
    desired=copy.deepcopy(doc)
    item=endpoint(desired)
    old=item.get('port',38412 if kind=='amf' else None)
    require_live(item.get('address')=='127.0.0.5' and old in (38412,38413) and target in (38412,38413),'Unexpected endpoint')
    # Restrict edits to the exact indentation and keys seen in this lab.
    prefix=r'^  ngap:\n    server:\n      - address: 127\.0\.0\.5' if kind=='amf' else r'^amfConfigs:\n  - address: 127\.0\.0\.5'
    indent='        ' if kind=='amf' else '    '
    matches=list(re.finditer(prefix+r'(?=\n)',data,re.M))
    require_live(len(matches)==1,'Unsupported YAML layout')
    k=matches[0].end()
    end=k
    if 'port' in item:
        token='\n'+indent+'port: '+str(old)
        require_live(data.startswith(token+'\n',k),'Unexpected port format')
        end+=len(token)
    updated=data[:k]+'\n'+indent+'port: '+str(target)+data[end:]
    item['port']=target
    require_live(yaml.safe_load(updated)==desired,'Unexpected YAML change')
    return old,updated

def live_root(*argv,inp=None):
    return sp.run(['sudo','-n',*map(str,argv)],input=inp,text=True,capture_output=True,check=True,timeout=25).stdout
def live_read(path):
    return live_root('/usr/bin/cat',path) if path==LIVE_AMF else path.read_text()
def live_write(path,expected,data):
    if path==LIVE_AMF:
        tmp=live_root('/usr/bin/mktemp','/etc/open5gs/.lab-amf.XXXXXXXX').strip()
        try:
            live_root('/usr/bin/cp','--preserve=all',path,tmp)
            live_root('/usr/bin/tee',tmp,inp=data)
            require_live(live_read(path)==expected,'AMF changed externally')
            live_root('/usr/bin/mv','-T',tmp,path)
        finally:live_root('/usr/bin/rm','-f',tmp)
    else:
        with tempfile.NamedTemporaryFile(dir=path.parent,mode='w',delete=False) as f:
            f.write(data)
            os.fchmod(f.fileno(),path.stat().st_mode&0o777)
        try:
            require_live(path.read_text()==expected,'gNB changed externally')
            os.replace(f.name,path)
        finally:Path(f.name).unlink(missing_ok=True)
def live_listens(port):
    pid=command('systemctl','show','-p','MainPID','--value','open5gs-amfd')
    require_live(pid.isdigit() and int(pid)>0,'AMF has no active PID')
    lines=live_root('/usr/bin/ss','-H','-l','-n','-S','-p').splitlines()
    return any('pid='+pid+',' in s and re.search(r'(?<![\d.])127\.0\.0\.5:'+str(port)+r'\s',s) for s in lines)
def live_drain():
    # Disable automatic session recreation until the UE process restarts.
    for k in LIVE_KEYS[1:]:
        if k not in children or children[k].poll() is not None:continue
        name='imsi-99970000000000'+k[-1]
        try:
            r=sp.run([str(sim/'build/nr-cli'),name,'--exec','deregister disable-5g'],
                     cwd=sim,capture_output=True,timeout=5)
            print(k,'disable-5g exit',r.returncode, (r.stdout+r.stderr)[:160].decode(errors='replace').strip(),flush=True)
        except (OSError,sp.TimeoutExpired) as exc:
            print(k,'release unavailable',type(exc).__name__,flush=True)
    stable=0
    for _ in range(15):
        time.sleep(1)
        now=counts(get('/api/monitoring/metrics',5))
        print('Drain gNB/registered/SMF/UPF',now,flush=True)
        stable=stable+1 if now[1:]==(0,0,0) else 0
        if stable>=3:return True
    return False

def live_stop():
    for k in reversed(LIVE_KEYS):
        p=children.get(k)
        if p and p.poll() is None:
            p.send_signal(signal.SIGINT)
            p.wait(timeout=10)
        children.pop(k,None)
    for _ in range(16):
        if not active_ids() and 'gnb' not in processes() and not any((Path('/run/netns')/tunnel(i)).exists() for i in ('001','002','003')):
            return
        time.sleep(.5)
    raise RuntimeError('Radio processes or namespaces remain')
def live_healthy():
    now=counts(get('/api/monitoring/metrics',10))
    print('Health gNB/registered/SMF/UPF',now,flush=True)
    if now!=(1,3,3,3):return False
    replies={i:ping(i,'10.45.0.1') for i in ('001','002','003')}
    print('Gateway replies',replies,flush=True)
    return all(v is True for v in replies.values())
def live_start(port):
    live_root('/usr/bin/systemctl','restart','open5gs-amfd')
    for _ in range(20):
        time.sleep(1)
        if live_listens(port):break
    else:raise RuntimeError('AMF listener missing')
    for k in LIVE_KEYS:
        exe='./build/nr-gnb' if k=='gnb' else './build/nr-ue'
        launch(k,['sudo','-n',exe,'-c','./config/'+configs[k]],sim)
        time.sleep(2)
        if k=='gnb':
            wait_for(lambda:counts(get('/api/monitoring/metrics',10))[0]==1,30,'gNB')
    wait_for(live_healthy,55,'3 sessions and gateway replies')
def live_target(port):
    n=get('/api/netconf/amf',25)
    a=ET.parse(startup).find('{urn:yashwanth:open5gs-management}core/{*}amf')
    require_live(n.get('writable') and n.get('running')==dict(enabled=True,address='127.0.0.5',port=port)
        and a is not None and a.findtext('{*}port')==str(port) and a.findtext('{*}address')=='127.0.0.5'
        and a.findtext('{*}enabled') in ('true','1'),'Refresh configuration. Saved and running Yuma must match the requested port.')
def live_run(mode,port):
    require_live(sys.stdin.isatty(),'Interactive launcher required')
    require_live(all(k in children and children[k].poll() is None for k in LIVE_KEYS),'Start all radios with this launcher')
    require_live(sorted(active_ids())==sorted(configs[k] for k in LIVE_KEYS[1:]) and len(sp.check_output(['ps','-C','nr-gnb','-o','pid=']).split())==1,'Unexpected radios')
    live_target(port)
    print('Live AMF '+mode+' requested. Authenticate locally if prompted.',flush=True)
    sp.run(['sudo','-v'],check=True,timeout=30)
    files=[LIVE_AMF,LIVE_GNB]
    require_live(all(f.is_file() and not f.is_symlink() for f in files),'Unexpected configuration files')
    before=[live_read(f) for f in files]
    (old,a),(g,b)=[live_plan(v,k,port) for v,k in zip(before,['amf','gnb'])]
    require_live(old==g and live_listens(old),'AMF listener and both YAML ports must agree')
    require_live(live_healthy(),'Baseline needs 1 gNB, 3 UEs, 3 SMF/UPF sessions and gateway replies')
    msg=f'Verified current port {old}. Staged port {port}.'
    if old==port or mode=='check':return msg+' No files changed.'
    require_live(not any(re.search(':'+str(port)+r'\s',s) for s in live_root('/usr/bin/ss','-HlnS').splitlines()),'Target port in use')
    print(msg+' Disconnect all three UEs and restart AMF? Type APPLY '+str(port)+' within 30 seconds:',flush=True)
    require_live(select.select([sys.stdin],[],[],30)[0] and sys.stdin.readline().strip()=='APPLY '+str(port),'Cancelled before changes')
    live_target(port)
    folder=Path(tempfile.mkdtemp(prefix='live-backup-',dir=project))
    for f,v in zip(files,before):(folder/f.name).write_text(v)
    print('Private live backup:',folder,flush=True)
    after=[a,b]
    changed=False
    require_live(live_drain(),'Drain incomplete. No YAML changes. Check metrics and restart disabled UEs via the dashboard.')
    try:
        live_stop()
        for f,v,w in zip(files,before,after):live_write(f,v,w)
        changed=True
        live_start(port)
        live_target(port)
        return f'Live port {port} verified. All three tunnels reached the gateway.'
    except BaseException as cause:
        print('Transition failed:',type(cause).__name__,str(cause) if isinstance(cause,RuntimeError) else '',flush=True)
        print('Restoring live configuration.',flush=True)
        if changed:
            try:
                if not live_drain():print('Rollback drain incomplete',flush=True)
            except Exception as exc:print('Rollback drain error',type(exc).__name__,flush=True)
        problems=[]
        try:live_stop()
        except Exception:problems.append('radio shutdown')
        for f,v,w in zip(files,before,after):
            try:
                if live_read(f)!=v:live_write(f,w,v)
            except Exception:problems.append(f.name)
        if not problems:
            try:live_start(old)
            except Exception as exc:
                print('Rollback health:',str(exc) if isinstance(exc,RuntimeError) else type(exc).__name__,flush=True)
                problems.append('health check')
        if problems:raise RuntimeError('Rollback incomplete: '+', '.join(problems)+'. Inspect '+str(folder)) from cause
        raise RuntimeError(f'Live rollback verified on {old}. Yuma remains staged. Restore Yuma separately.') from cause
def live_reply(request):
    try:
        mode,port=request.split('-')[1:]
        msg=live_run(mode,int(port))
        print(msg,flush=True)
        return {'message':msg}
    except Exception as e:
        msg=str(e) if isinstance(e,RuntimeError) else 'Check failed: '+type(e).__name__+'. Inspect launcher permissions and configuration.'
        print(msg,flush=True)
        return {'error':msg}

def supervise():
    if not children:return
    managed.update(set(children)&{'ue1','ue2','ue3'})
    print('Keep this terminal open. Ctrl+C stops launcher children. Logs:',logs,flush=True)
    if control.is_socket():control.unlink()
    with socket.socket(socket.AF_UNIX) as server:
        server.bind(str(control))
        try:
            server.listen(1)
            server.settimeout(1)
            while children:
                for name,p in list(children.items()):
                    if p.poll() is not None:
                        print(name,'exited:',p.returncode,flush=True)
                        del children[name]
                try:conn,_=server.accept()
                except socket.timeout:continue
                with conn:
                    conn.settimeout(2)
                    if struct.unpack('3i',conn.getsockopt(socket.SOL_SOCKET,socket.SO_PEERCRED,12))[1]!=os.getuid():continue
                    try:
                        request=conn.recv(64).decode()
                        if re.fullmatch(r'live-(check|apply)-(38412|38413)',request):
                            reply=live_reply(request)
                        else:
                            match=re.fullmatch(r'(restart|recover)-00([123])',request)
                            if not match:raise RuntimeError('Invalid request')
                            reply={'message':recover(match[1],'00'+match[2])}
                    except RuntimeError as e:reply={'error':str(e)}
                    except (ValueError,OSError,sp.SubprocessError) as e:
                        print('Recovery:',e,flush=True)
                        reply={'error':'Check launcher terminal and refresh UE status before retrying.'}
                    try:conn.sendall(json.dumps(reply).encode())
                    except OSError:pass
        finally:control.unlink(missing_ok=True)
def main():
    global logs
    parser=argparse.ArgumentParser()
    parser.add_argument('action',choices=['status','start'],nargs='?',default='status')
    parser.add_argument('--write',action='store_true',help='Enable commits for a newly started dashboard')
    parser.add_argument('--probe',action='store_true',help='Start the optional 30-minute sudo ping helper')
    args=parser.parse_args()
    if not os.getuid():sys.exit('Run as your usual Ubuntu user, without sudo.')
    if args.action=='status':return 0 if report() else 1
    os.umask(0o077)
    lock=(project/'.lab5g.lock').open('a')
    try:fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except BlockingIOError:sys.exit('Launcher already running. Use status.')
    logs=Path(tempfile.mkdtemp(prefix='lab-logs-',dir=project))
    print('Private logs:',logs,flush=True)
    try:
        try:start(args)
        except (RuntimeError,OSError,sp.CalledProcessError) as exc:
            print('Startup paused:',exc,flush=True)
            if not children:return 1
        supervise()
    except KeyboardInterrupt:
        print('Closing launcher. System services and pre-existing processes are left running.')
        for p in reversed(list(children.values())):
            if p.poll() is None:
                try:p.send_signal(signal.SIGINT)
                except ProcessLookupError:pass
        for name,p in children.items():
            try:p.wait(timeout=6)
            except sp.TimeoutExpired:print(name,'still running. Check status.')
if __name__=='__main__':sys.exit(main())

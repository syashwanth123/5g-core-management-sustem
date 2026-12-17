import concurrent.futures as cf
import datetime, json, os, re, socket, subprocess, sys
from pathlib import Path
cli=Path.home()/'UERANSIM/build/nr-cli'
sock='/run/5g-ue-probe-'+str(os.getuid())+'.sock'

def call(*args):
    try:
        p=subprocess.run([str(cli),*args],timeout=2,capture_output=True,text=True)
        return p.stdout if p.returncode==0 else ''
    except (OSError,subprocess.TimeoutExpired,UnicodeError):
        return ''

def field(text,name):
    m=re.search(r'(?m)^[ \t]*'+re.escape(name)+r':[ \t]*([^\s]+)',text)
    return m[1][:48] if m else None

def row(imsi):
    user='imsi-'+imsi
    status=call(user,'--exec','status')
    sessions=call(user,'--exec','ps-list')
    items=re.split(r'(?m)^\s*PDU Session\s*(\d+):',sessions)
    internet=[(i,s) for i,s in zip(items[1::2],items[2::2]) if field(s,'apn')=='internet']
    sid,session=next(((i,s) for i,s in internet if field(s,'state')=='PS-ACTIVE'),(None,''))
    if not sid and internet: sid,session=internet[0]
    return dict(id=imsi[-3:],cm=field(status,'cm-state'),rm=field(status,'rm-state'),
        state=field(session,'state'),ip=field(session,'address'),sid=sid,
        count=sum(field(s,'state')=='PS-ACTIVE' for _,s in internet) if internet else None)

def read():
    nodes=sorted(set(re.findall(r'(?m)^\s*imsi-(999700000000\d{3})\s*$',call('--dump'))))
    if not nodes: return {'error':'No lab UEs discovered. Check nr-cli --dump and the UE processes.'}
    with cf.ThreadPoolExecutor(max_workers=6) as pool:
        rows=list(pool.map(row,nodes[:6]))
    return dict(rows=rows,truncated=len(nodes)>6,helper=Path(sock).is_socket())

def probe():
    try:
        with socket.socket(socket.AF_UNIX) as s:
            s.settimeout(12)
            s.connect(sock)
            with s.makefile() as f: return json.loads(f.readline(4096))
    except (OSError,ValueError):
        return {'error':'Probe unavailable. Start the optional local probe helper.'}

def control(action):
    try:
        with socket.socket(socket.AF_UNIX) as c:
            c.settimeout(85)
            c.connect(str(Path.home()/'5g-mgmt/.ue-recovery.sock'))
            c.sendall(action.encode())
            with c.makefile() as stream:return json.load(stream)
    except (OSError,ValueError):
        return {'error':'Recovery unavailable or timed out. Check launcher and refresh before retrying.'}

if __name__=='__main__':
    result=probe() if sys.argv[1]=='probe' else read() if sys.argv[1]=='read' else control(sys.argv[1])
    result['time']=datetime.datetime.now(datetime.timezone.utc).isoformat()
    print(json.dumps(result))

"""Optional foreground helper. No client parameters, shell, or persistent sudo policy."""
import concurrent.futures as cf
import json,os,re,socket,shutil,subprocess,time
from pathlib import Path
IP=shutil.which('ip',path='/usr/sbin:/usr/bin:/sbin:/bin') or '/usr/sbin/ip'
def test(ns):
    def run(*args):
        return subprocess.run([IP,'netns','exec',ns,*args],
            env={'PATH':'/usr/sbin:/usr/bin:/sbin:/bin','LC_ALL':'C'},
            capture_output=True,text=True,timeout=6)
    try:
        info=run(IP,'-4','-o','addr','show','dev','uesimtun0')
        addr=re.search(r'inet (10\.45\.\d+\.\d+)/',info.stdout)
        if not addr: return None
        p=run('/usr/bin/ping','-n','-I','uesimtun0','-c','3','-W','1','-w','5','8.8.8.8')
        loss=re.search(r'([\d.]+)% packet loss',p.stdout)
        avg=re.search(r'= [\d.]+/([\d.]+)/',p.stdout)
        if not loss or p.returncode not in (0,1): return None
        return dict(ip=addr[1],loss=float(loss[1]),ms=float(avg[1]) if avg else None)
    except (OSError,subprocess.TimeoutExpired,ValueError): return None

def main():
    uid=int(os.environ.get('SUDO_UID',0))
    if os.geteuid()!=0 or uid<=0: raise SystemExit('Run from a normal user terminal via sudo python3 -I.')
    path=Path('/run/5g-ue-probe-'+str(uid)+'.sock')
    os.umask(0o177)
    with socket.socket(socket.AF_UNIX) as server:
        server.bind(str(path))
        try:
            os.chown(path,uid,-1)
            server.listen(1)
            server.settimeout(1)
            print('Ready for on-demand checks for 30 minutes. Ctrl+C to exit.',flush=True)
            end=time.monotonic()+1800
            next_test=0
            while time.monotonic()<end:
                try: conn,_=server.accept()
                except socket.timeout: continue
                with conn:
                    if time.monotonic()<next_test: data={'error':'Wait 15 seconds before testing again.'}
                    else:
                        next_test=time.monotonic()+15
                        names=sorted(p.name for p in Path('/run/netns').glob('ueransim-*')
                            if re.fullmatch(r'ueransim-999700000000\d{3}-internet-psi\d{1,2}',p.name)
                            and not p.is_symlink())[:6]
                        with cf.ThreadPoolExecutor(max_workers=6) as pool:
                            data={'tests':dict(zip([n.split('-')[1][-3:]+'/'+n.split('psi')[-1] for n in names],pool.map(test,names)))}
                    try: conn.sendall((json.dumps(data)+'\n').encode())
                    except OSError: pass
        except KeyboardInterrupt: pass
        finally: path.unlink(missing_ok=True)
if __name__=='__main__': main()

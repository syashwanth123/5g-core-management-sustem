"""Run with /usr/bin/python3 as lab owner. Only --ping sends external traffic."""
from pathlib import Path
import argparse, subprocess as sp, sys, re, ipaddress
home=Path.home()
project=home/'5g-mgmt'

def run(*args):
    return sp.check_output(args,cwd=project,text=True,timeout=160,stderr=sp.STDOUT)

def checks(status,sockets,ns):
    yield 'Launcher health', 'Lab checks passed.' in status and 'Required system services: active' in status
    yield 'SSH, NETCONF and ogstun', 'SSH 2222: True  NETCONF socket: True  ogstun: True' in status
    yield 'Forwarding', 'IPv4 forwarding: 1' in status.splitlines()
    yield 'Management interfaces on 38412',bool(re.search(r'saved AMF: match\s*\| port: 38412\s*\| writable: True',status))
    yield 'Live AMF SCTP port',bool(re.search(r'\s127\.0\.0\.5:38412\s',sockets)) and '127.0.0.5:38413 ' not in sockets
    rows=re.findall(r'^UE (\d+) (\S+) RM-REGISTERED \S+ PS-ACTIVE$',status,re.M)
    yield 'Three registered UEs with sessions',sorted(k for k,v in rows)==['001','002','003']
    try:
        ips={ipaddress.IPv4Address(v) for k,v in rows}
    except ValueError:
        ips=set()
    yield 'Distinct UE addresses in subnet',len(ips)==3 and all(i in ipaddress.ip_network('10.45.0.0/16') and str(i) not in ('10.45.0.0','10.45.0.1','10.45.255.255') for i in ips)
    yield 'Expected UE namespaces',{x.split()[0] for x in ns.splitlines() if x.startswith('ueransim-')}=={namespace(i) for i in '123'}

def namespace(i):
    return 'ueransim-99970000000000'+i+'-internet-psi1'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ping',action='store_true')
    args=parser.parse_args()
    results=[]
    def record(name,ok):
        print('PASS' if ok else 'FAIL',name,flush=True)
        results.append(ok)
    try:
        status=run('./lab5g.py','status')
        for label,ok in checks(status,run('ss','-HlnS'),run('ip','netns','list')):
            record(label,ok)
        run('/usr/bin/python3',Path(__file__).resolve().with_name('amf-check.py'))
        record('Yuma, Open5GS and gNB files agree',True)
    except (OSError,sp.SubprocessError) as exc:
        print('Check could not finish:',type(exc).__name__,getattr(exc,'cmd',''))
        return 2
    if args.ping:
        for i in '123':
            try:
                result=run('sudo','-n','/usr/sbin/ip','netns','exec',namespace(i),'/usr/bin/ping','-I','uesimtun0','-c','3','-W','2','8.8.8.8')
                ok=bool(re.search(r'(?m)^3 [^,]+, 3 ',result))
            except (OSError,sp.SubprocessError):
                ok=False
            record('UE 00'+i+' external ping (3/3)',ok)
    print(sum(results),'of',len(results),'passed')
    return int(not all(results))
if __name__=='__main__':
    sys.exit(main())

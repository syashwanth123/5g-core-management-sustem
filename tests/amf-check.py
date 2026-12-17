"""Read-only AMF adapter preflight. Run as the lab owner."""
from pathlib import Path
import sys, subprocess, xml.etree.ElementTree as ET
try:
    import yaml
except ImportError:
    sys.exit("PyYAML unavailable. Install python3-yaml for /usr/bin/python3.")
def pair(record,default=None):
    host=record['address']
    if isinstance(host,list) and len(host)==1:host=host[0]
    port=record.get('port',default)
    if not isinstance(host,str) or type(port)!=int or not 1<=port<=65535:raise ValueError()
    return host,port
def compare(xml,amf,gnb):
    node=ET.fromstring(xml).find('.//{urn:yashwanth:open5gs-management}amf')
    if node is None:raise ValueError()
    vals={e.tag.split('}')[-1]:e.text for e in node}
    desired=pair(dict(address=vals['address'],port=int(vals['port'])))
    servers=yaml.safe_load(amf)['amf']['ngap']['server']
    peers=yaml.safe_load(gnb)['amfConfigs']
    if not all(isinstance(x,list) and len(x)==1 for x in [servers,peers]):
        sys.exit('Multiple or unsupported NGAP endpoints. Review manually.')
    listener=pair(servers[0],38412)
    peer=pair(peers[0])
    print('Yuma saved',desired,'enabled',vals['enabled'])
    print('Open5GS NGAP',listener,'(assumed default port)' if 'port' not in servers[0] else '(explicit port)')
    print('UERANSIM gNB target',peer)
    return desired==listener==peer and vals['enabled']=='true'
if __name__=='__main__':
    h=Path.home()
    try:
        f=Path('/etc/open5gs/amf.yaml')
        try:amf=f.read_text()
        except PermissionError:amf=subprocess.check_output(['sudo','/usr/bin/cat',str(f)],text=True)
        ok=compare((h/'5g-mgmt/netconf-config/persistent/amf.xml').read_text(),amf,
                   (h/'UERANSIM/config/open5gs-gnb.yaml').read_text())
    except (OSError,KeyError,TypeError,ValueError,ET.ParseError,yaml.YAMLError,subprocess.CalledProcessError) as e:
        sys.exit('Could not verify configuration: '+type(e).__name__+'. No files changed.')
    print('File endpoints agree.' if ok else 'Configuration mismatch or disabled AMF. Review before applying.')
    print('Files only. No service changes or live socket tests.')
    sys.exit(0 if ok else 1)

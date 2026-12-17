"""Local verification. No service restarts or configuration changes."""
import getpass,urllib.request as u,urllib.parse as p,urllib.error as err,json,http.cookiejar,sys
from html.parser import HTMLParser
from pathlib import Path
class Token(HTMLParser):
    value=None
    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        if tag=='input' and a.get('name')=='_csrf':self.value=a.get('value')
class Direct(u.HTTPRedirectHandler):
    def redirect_request(self,*args):return None
def client():return u.build_opener(u.ProxyHandler({}),Direct(),u.HTTPCookieProcessor(http.cookiejar.CookieJar()))
def check(c,path,want,data=None,h=None):
    req=u.Request('http://127.0.0.1:8080'+path,data=data,headers=h or {})
    try:r=c.open(req,timeout=50)
    except err.HTTPError as e:r=e
    with r:
        if r.status!=want:sys.exit(f'{path} expected {want}, got {r.status}. Check login and server logs.')
        print(r.status,path)
        return r.read()
c=client()
check(c,'/api/audit',401)
for path in ['/api/session','/api/alarms','/api/subscribers','/restconf','/api/monitoring/metrics']:check(c,path,401)
key={'X-Lab-Reader':(Path.home()/'.config/5g-mgmt/reader.key').read_text().strip()}
for path in ['/api/monitoring/metrics','/api/monitoring/ues','/api/netconf/amf','/restconf/data/open5gs-management:core/amf']:check(c,path,200,h=key)
check(c,'/api/subscribers',401,h=key)
parser=Token();parser.feed(check(c,'/login',200).decode())
if not parser.value:sys.exit('Login form CSRF token missing')
name=input('Dashboard username: ')
data=p.urlencode(dict(username=name,password=getpass.getpass('Password: '),_csrf=parser.value)).encode()
check(c,'/login',302,data)
s=json.loads(check(c,'/api/session',200));print('Role',s['role'])
check(c,'/api/users',200 if s['role']=='ADMIN' else 403)
check(c,'/api/alarms',200)
check(c,'/api/users',403,b'{}',{'Content-Type':'application/json'})
h={s['header']:s['csrf'],'X-Alarm-UI':'1','Origin':'http://127.0.0.1:8080'}
check(c,'/api/alarms/00000000-0000-0000-0000-000000000000/ack',403 if s['role']=='VIEWER' else 409,b'',h)
audit=check(c,'/api/audit',200 if s['role']=='ADMIN' else 403)
if s['role']=='ADMIN':
    history=json.loads(audit)
    for action,result in [('POST Sign in','Accepted'),('POST Acknowledge alarm','Failed')]:
        if not any(row['actor']==name and row['activity']==action and row['result']==result for row in history):
            sys.exit('Missing audit event: '+action)
    print('Admin audit events found')
check(c,'/logout',302,b'',h);check(c,'/api/session',401)
print('Access checks passed for',name)

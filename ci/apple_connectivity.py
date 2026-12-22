"""Preserve hosted macOS resolver settings and test only public, unauthenticated TLS."""
import ipaddress
import json
import pathlib
import socket
import ssl
import subprocess
import sys
import time

import truststore

saved = pathlib.Path(__file__).with_name('resolver-before.json')
def original(field):
    data = subprocess.check_output(['/usr/sbin/networksetup','-get'+field,'Ethernet'],text=True).strip()
    if data.startswith("There aren't any "):
        return []
    result = data.splitlines()
    if not result or any(' ' in v or not v or v.startswith('-') for v in result):
        raise SystemExit("Unrecognized resolver settings; refusing to overwrite")
    if field == 'dnsservers':
        for value in result:
            ipaddress.ip_address(value)
    return result

def restore():
    before=json.loads(saved.read_text())
    fields=['dnsservers','searchdomains']
    changed=[field for field in fields if original(field)!=before[field]]
    for field in changed:
        subprocess.run(['sudo','-n','/usr/sbin/networksetup','-set'+field,'Ethernet',
                        *(before[field] or ['Empty'])],check=True)
    if changed:
        subprocess.run(['sudo','-n','/usr/bin/dscacheutil','-flushcache'],check=True)
        time.sleep(2)
    if not all(original(f)==before[f] for f in fields):
        raise SystemExit("Network settings were not restored")
    print("Original resolver settings verified. Reverted fields:",len(changed))

def check(host):
    for i in range(3):
        try:
            socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)
            ctx=truststore.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
            with socket.create_connection((host,443),timeout=9) as conn:
                with ctx.wrap_socket(conn, server_hostname=host) as tls:
                    if not tls.getpeercert(binary_form=True):
                        raise RuntimeError('No peer certificate')
                    print('PASS DNS + verified TLS',host,tls.version(),flush=True)
                    return
        except (OSError,RuntimeError) as e:
            print('Connectivity failure',host,type(e).__name__,getattr(e,'errno',None),flush=True)
            if i==2: raise SystemExit("Do not enter credentials. Apple service unavailable.")
            time.sleep(2)

if __name__=="__main__":
    if sys.argv[1]=='save':
        saved.write_text(json.dumps({k:original(k) for k in ['dnsservers','searchdomains']}))
        print('Recorded original network settings on this temporary Mac')
    elif sys.argv[1]=='restore':
        restore()
    elif sys.argv[1]!='check':
        raise SystemExit(2)
    for host in ('gsa.apple.com','developerservices2.apple.com'):
        check(host)

#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$HOME/5g-mgmt"
state="$PWD/netconf-config/persistent"
config="$state/amf.xml"
seed="$PWD/netconf-working-backup/amf-working.xml"
case "${1:-}" in
server)
    if pgrep -x netconfd >/dev/null; then
        echo 'A netconfd process is already running. Stop the old lab instance first.' >&2
        exit 1
    fi
    mkdir -p "$state"
    if [[ ! -e "$config" ]]; then
        tmp=$(mktemp "$state/.seed.XXXXXX")
        trap 'rm -f "$tmp"' EXIT
        cp "$seed" "$tmp"
        ln "$tmp" "$config"
        rm "$tmp"
        trap - EXIT
    fi
    python3 - "$config" <<'PY'
import sys,xml.etree.ElementTree as ET
root=ET.parse(sys.argv[1]).getroot()
n=root.find('{urn:ietf:params:xml:ns:yang:ietf-netconf-acm}nacm')
if n is None or n.findtext('{*}enable-nacm')!='true' or n.findtext('{*}write-default')!='deny' or len(n.findall('{*}rule-list/{*}rule'))!=9:
    sys.exit('Unexpected NACM settings. Inspect the persistent configuration.')
print('Startup file',sys.argv[1])
PY
    exec /usr/sbin/netconfd --port=2222 --ncxserver-sockname=/tmp/ncxserver.sock \
        --modpath="$PWD/src/main/resources/yang:/usr/share/yuma/modules" \
        --module=open5gs-management --startup="$config" --log-level=info
    ;;
app|app-write)
    [[ -S /tmp/ncxserver.sock ]] || { echo 'Start the server first.' >&2; exit 1; }
    NETCONF_HOST_PIN=$(for key in /etc/ssh/ssh_host_*_key.pub; do
        ssh-keygen -E sha256 -lf "$key" | awk '{print $2}'
    done | paste -sd, -)
    [[ -n "$NETCONF_HOST_PIN" ]] || exit 1
    export NETCONF_HOST_PIN
    export NETCONF_ENABLE_COMMIT=false
    if [[ "$1" == app-write ]]; then export NETCONF_ENABLE_COMMIT=true; fi
    echo "Commits enabled: $NETCONF_ENABLE_COMMIT"
    IFS= read -r -s -p 'Local SSH password: ' NETCONF_PASSWORD </dev/tty
    echo
    [[ -n "$NETCONF_PASSWORD" ]] || { echo 'Empty password.' >&2; exit 1; }
    export NETCONF_PASSWORD
    runner=mvn
    if [[ -x ./mvnw ]]; then runner=./mvnw; fi
    exec "$runner" spring-boot:run -Dspring-boot.run.arguments=--server.address=127.0.0.1
    ;;
check)
    printf 'X-Lab-Reader: %s\n' "$(<"$HOME/.config/5g-mgmt/reader.key")" | curl -q -H @- --noproxy '*' -fsS --max-time 45 http://127.0.0.1:8080/api/netconf/amf |
    python3 -c '
import json,sys,xml.etree.ElementTree as ET
d=json.load(sys.stdin)
a=ET.parse(sys.argv[1]).find("{urn:yashwanth:open5gs-management}core/{*}amf")
disk=dict(enabled=a.findtext("{*}enabled") in ("true","1"),address=a.findtext("{*}address"),port=int(a.findtext("{*}port")))
print("Running",d["running"],"File",disk,"Writable",d["writable"],"Undo",d["undo"])
if disk!=d["running"] or (sys.argv[2] and disk["port"]!=int(sys.argv[2])):
    sys.exit("Mismatch. Stop and inspect before editing.")
print("AMF values match.")
' "$config" "${2:-}"
    ;;
*) echo 'Usage: bash netconf-lab.sh server | app | app-write | check [expected-port]' >&2; exit 2;;
esac

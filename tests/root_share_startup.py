"""Run the actual generated root shell against command fixtures without root privileges."""
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

source = Path("app/src/root/java/ru/colpak/share/RootShare.java").read_text()
expression = source.split("String script=", 1)[1].split("child=new ProcessBuilder", 1)[0].strip().removesuffix(";")
expression = expression.replace('(PhoneVpnService.handlesDns?"1":"0")', '"1"')
values = {"ap": "ap_br_wlan0", "vpn": "tun0", "gateway": "10.140.231.1",
          "tag": "colpak-root-test", "PhoneVpnConfig.TUN_DNS": "172.19.0.1"}
script = ""
for token in re.split(r'("(?:[^"\\]|\\.)*")', expression):
    if token.startswith('"'):
        script += json.loads(token)
    else:
        for part in token.split("+"):
            part = part.strip()
            if part:
                script += values[part]
subprocess.run(["bash", "-n"], input=script, text=True, check=True)

fixture = """
id(){ echo 0; }
ip(){ return 0; }
tc(){ return 0; }
iptables(){
    printf '%s\\n' "$*" >> "$CALLS"
    case "$*" in *addrtype*) echo "unsupported addrtype" >&2; return 2;; esac
    if [ "$FAIL_TCP" = 1 ]; then
        case "$*" in *"-t nat -I PREROUTING"*" -p tcp "*) echo "fixture TCP DNS failure" >&2; return 2;; esac
    fi
    return 0
}
"""
with tempfile.TemporaryDirectory() as folder:
    folder = Path(folder)
    environment = folder / "env.sh"
    environment.write_text(fixture)
    calls = folder / "calls"
    for fail_tcp in ("0", "1"):
        calls.write_text("")
        result = subprocess.run(["bash"], input=script, text=True, capture_output=True,
                                env={**os.environ, "BASH_ENV": str(environment), "CALLS": str(calls),
                                     "FAIL_TCP": fail_tcp}, timeout=5)
        commands = calls.read_text()
        assert "-d 10.140.231.1/32" in commands
        if fail_tcp == "0":
            assert result.returncode == 0, result.stderr
            assert "COLPAK_READY" in result.stdout
            assert "-t nat -D PREROUTING -i ap_br_wlan0 -p udp" in commands
            assert "-t nat -D PREROUTING -i ap_br_wlan0 -p tcp" in commands
        else:
            assert result.returncode == 21
            assert "COLPAK_READY" not in result.stdout
            assert "fixture TCP DNS failure" in result.stderr
            assert "COLPAK_ROOT_EXIT=21" in result.stdout
            assert "-t nat -D PREROUTING -i ap_br_wlan0 -p udp" in commands
            assert "-t nat -D PREROUTING -i ap_br_wlan0 -p tcp" not in commands
    # Android can pause the Java heartbeat while a client remains connected.
    script_file = folder / "root-share.sh"
    script_file.write_text(script)
    with subprocess.Popen(["bash", str(script_file)], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE, text=True, env={**os.environ,
                          "BASH_ENV": str(environment), "CALLS": str(calls), "FAIL_TCP": "0"}) as child:
        assert child.stdout.readline().strip() == "COLPAK_READY"
        try:
            child.wait(timeout=6)
        except subprocess.TimeoutExpired:
            pass
        else:
            raise AssertionError("A heartbeat delay removed active hotspot routes")
        output, errors = child.communicate("refresh\n", timeout=5)
        assert child.returncode == 0, errors
        assert output.count("CP_END") >= 2, output
print("PASS root startup and rollback after partial DNS failure")

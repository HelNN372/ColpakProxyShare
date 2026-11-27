"""Verify both traffic kinds reach distinct configured engines/server endpoints."""
import json
import pathlib
import socket
import socketserver
import subprocess
import sys
import threading
import time
from tempfile import TemporaryDirectory

def exact(sock, size):
    data = bytearray()
    while len(data) < size:
        chunk = sock.recv(size - len(data))
        if not chunk:
            raise EOFError()
        data.extend(chunk)
    return bytes(data)

class TcpEcho(socketserver.BaseRequestHandler):
    def handle(self):
        self.request.sendall(self.request.recv(1024))

class UdpEcho(socketserver.BaseRequestHandler):
    def handle(self):
        data, sock = self.request
        sock.sendto(data, self.client_address)

def run_requests(port):
    def dial(command, target):
        control = socket.create_connection(("127.0.0.1", port), timeout=8)
        control.sendall(b"\x05\x01\x02")
        assert exact(control, 2) == b"\x05\x02"
        control.sendall(b"\x01\x06tester\x0dtest-password")
        assert exact(control, 2) == b"\x01\x00"
        control.sendall(bytes([5, command, 0, 1]) + socket.inet_aton("127.0.0.1") + target.to_bytes(2, "big"))
        assert exact(control, 4) == b"\x05\x00\x00\x01"
        addr = socket.inet_ntoa(exact(control, 4))
        bound_port = int.from_bytes(exact(control, 2), "big")
        return control, ("127.0.0.1" if addr == "0.0.0.0" else addr, bound_port)

    control, _ = dial(1, 29080)
    with control:
        control.sendall(b"tcp-echo")
        assert exact(control, 8) == b"tcp-echo"
    control, relay = dial(3, 0)
    with control, socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp:
        udp.settimeout(8)
        udp.sendto(b"\0\0\0\x01" + socket.inet_aton("127.0.0.1") + (29081).to_bytes(2, "big") + b"udp-echo", relay)
        assert udp.recv(1024).endswith(b"udp-echo")

def main(fixture, sing, xray):
    processes = []
    with TemporaryDirectory() as temp, socketserver.ThreadingTCPServer(("127.0.0.1", 29080), TcpEcho) as tcp, socketserver.ThreadingUDPServer(("127.0.0.1", 29081), UdpEcho) as udp:
        root = pathlib.Path(temp)
        for server in (tcp, udp):
            threading.Thread(target=server.serve_forever, daemon=True).start()
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-subj","/CN=localhost","-days","1","-keyout",str(root/"key"),"-out",str(root/"crt")], check=True, capture_output=True)
        hy_inbounds = [{"type":"hysteria2","tag":tag,"listen":"127.0.0.1","listen_port":port,"users":[{"password":"test-hy2"}],"tls":{"enabled":True,"certificate_path":str(root/"crt"),"key_path":str(root/"key")}} for tag,port in [("hy-one",24444),("hy-two",24445)]]
        (root/"hy.json").write_text(json.dumps({"inbounds":hy_inbounds,"outbounds":[{"type":"direct"}]}))
        v_inbounds = [{"protocol":"vless","tag":tag,"listen":"127.0.0.1","port":port,"settings":{"clients":[{"id":"bf000d23-0752-40b4-affe-68f7707a9661"}],"decryption":"none"}} for tag,port in [("v-one",24443),("v-two",24446)]]
        (root/"v.json").write_text(json.dumps({"log":{"loglevel":"info"},"inbounds":v_inbounds,"outbounds":[{"protocol":"freedom","tag":"local","settings":{"finalRules":[{"action":"allow","ip":["127.0.0.1/32"],"port":"29080-29081"}]}}],"routing":{"rules":[{"type":"field","inboundTag":["v-one","v-two"],"outboundTag":"local"}]}}))
        def start(binary, config, log, ready_port=None):
            with log.open("wb") as output:
                child = subprocess.Popen([binary,"run","-c",str(config)],stdout=output,stderr=subprocess.STDOUT,env={"COLPAK_PROXY_ONLY":"1"})
            processes.append(child)
            if ready_port:
                for _ in range(60):
                    if child.poll() is not None:
                        raise AssertionError(log.read_text())
                    try:
                        socket.create_connection(("127.0.0.1",ready_port),timeout=.1).close()
                        break
                    except OSError:
                        time.sleep(.05)
                else:
                    raise AssertionError(log.read_text())
        try:
            start(sing, root/"hy.json", root/"hy.log")
            start(xray, root/"v.json", root/"v.log", 24443)
            start(xray, fixture/"bridge.json", root/"bridge.log", 20819)
            for index, expected in enumerate([("v-one","hy-one"),("hy-one","v-one"),("hy-one","hy-two"),("v-one","v-two")]):
                logs=[root/"hy.log",root/"v.log"]
                offsets=[p.stat().st_size for p in logs]
                start(xray if index==3 else sing,fixture/f"split-{index}.json",root/f"main-{index}.log",20820+index)
                run_requests(20820+index)
                lines="\n".join(p.read_bytes()[offset:].decode(errors="replace") for p,offset in zip(logs,offsets)).splitlines()
                for tag,port in zip(expected,(29080,29081)):
                    assert any(tag in line and str(port) in line for line in lines), (index,tag,lines)
                print(f"PASS TCP via {expected[0]}, UDP via {expected[1]}",flush=True)
        except Exception:
            for log in root.glob("*.log"):
                print(log.name,log.read_text(),file=sys.stderr)
            raise
        finally:
            for child in reversed(processes):
                if child.poll() is None:
                    child.kill()
                child.wait()

if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), *sys.argv[2:])

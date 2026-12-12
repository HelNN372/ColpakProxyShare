"""Verify system DNS exclusions and encrypted VPN DNS using the generated app configuration."""
import http.server
import json
import os
from pathlib import Path
import select
import socket
import socketserver
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time

config = json.load(open(sys.argv[2]))
vpn = config["dns"]["servers"][0]
assert vpn["type"] == "https" and vpn["detour"] == "shared-proxy"
assert vpn["tls"]["enabled"] and not vpn["tls"].get("insecure", False)
seen = {"system": [], "vpn": []}

def answer(data, channel):
    seen[channel].append(data[12:-5])
    return (data[:2] + struct.pack("!5H", 0x8180, 1, 1, 0, 0) + data[12:]
            + bytes.fromhex("c00c000100010000003c0004c0000201"))

def exact(stream, length):
    data = b""
    while len(data) < length:
        chunk = stream.recv(length - len(data))
        if not chunk:
            raise EOFError()
        data += chunk
    return data

class Doh(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        data = self.rfile.read(int(self.headers["Content-Length"]))
        body = answer(data, "vpn")
        self.send_response(200)
        self.send_header("Content-Type", "application/dns-message")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def log_message(self, *args):
        pass

class Socks(socketserver.BaseRequestHandler):
    def handle(self):
        try:
            stream = self.request
            stream.settimeout(8)
            version, count = exact(stream, 2)
            assert version == 5 and 0 in exact(stream, count)
            stream.sendall(b"\x05\x00")
            assert exact(stream, 4) == b"\x05\x01\x00\x01"
            host = socket.inet_ntoa(exact(stream, 4))
            port = struct.unpack("!H", exact(stream, 2))[0]
            assert host == "127.0.0.1" and port == doh.server_port
            with socket.create_connection((host, port), timeout=5) as upstream:
                stream.sendall(bytes.fromhex("050000017f0000010000"))
                while True:
                    readable, _, _ = select.select([stream, upstream], [], [], 8)
                    if not readable:
                        return
                    for source in readable:
                        data = source.recv(65536)
                        if not data:
                            return
                        (upstream if source is stream else stream).sendall(data)
        except (OSError, EOFError):
            pass

with tempfile.TemporaryDirectory() as folder, socket.socket(type=socket.SOCK_DGRAM) as system:
    folder = Path(folder)
    cert, key = folder / "cert.pem", folder / "key.pem"
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                    "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost",
                    "-keyout", str(key), "-out", str(cert)], check=True, capture_output=True)
    doh = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Doh)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    doh.socket = context.wrap_socket(doh.socket, server_side=True)
    socks = socketserver.ThreadingTCPServer(("127.0.0.1", 0), Socks)
    socks.daemon_threads = True
    for server in (doh, socks):
        threading.Thread(target=server.serve_forever, daemon=True).start()
    system.bind(("127.0.0.1", 0))
    system.settimeout(10)
    def system_reply():
        for _ in range(2):
            data, peer = system.recvfrom(4096)
            system.sendto(answer(data, "system"), peer)
    primary = socket.socket(type=socket.SOCK_DGRAM)
    primary.bind(("127.0.0.1", 0))
    primary.settimeout(8)
    attempts = []
    def primary_reply():
        for _ in range(2):
            data, peer = primary.recvfrom(4096)
            attempts.append(data[12:-5])
            if len(attempts) == 1:
                primary.sendto(data[:2] + struct.pack("!5H", 0x8182, 1, 0, 0, 0) + data[12:], peer)
            # Ignore the second request to test the timeout.
    threading.Thread(target=primary_reply, daemon=True).start()
    threading.Thread(target=system_reply, daemon=True).start()
    vpn.update(server="127.0.0.1", server_port=doh.server_port,
               tls={"enabled": True, "server_name": "localhost", "certificate": [cert.read_text()]})
    config["dns"]["servers"][1]["server_port"] = primary.getsockname()[1]
    config["dns"]["servers"][2]["server_port"] = system.getsockname()[1]
    config["outbounds"][0]["server_port"] = socks.server_address[1]
    with socket.socket() as reserve:
        reserve.bind(("127.0.0.1", 0))
        port = reserve.getsockname()[1]
    config["inbounds"] = [{"type": "direct", "listen": "127.0.0.1", "listen_port": port,
                           "override_address": "172.19.0.1", "override_port": 53}]
    path = folder / "config.json"
    path.write_text(json.dumps(config))
    with tempfile.TemporaryFile() as log:
        process = subprocess.Popen([sys.argv[1], "run", "-c", str(path)], stdout=log, stderr=log,
                                   env={**os.environ, "COLPAK_PROXY_ONLY": "1"})
        try:
            for _ in range(100):
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=.1):
                        break
                except OSError:
                    if process.poll() is not None:
                        raise RuntimeError("DNS core exited")
                    time.sleep(.05)
            with socket.socket(type=socket.SOCK_DGRAM) as client:
                client.settimeout(6)
                names = [b"\x06yandex\x02ru", b"\x04test\x02ru", b"\x03www\x06google\x03com", b"\x03www\x04myip\x03com"]
                for name in names:
                    query = struct.pack("!6H", 123, 256, 1, 0, 0, 0) + name + bytes.fromhex("0000010001")
                    client.sendto(query, ("127.0.0.1", port))
                    response = client.recv(4096)
                    assert response[:2] == query[:2] and bytes.fromhex("c0000201") in response
            assert attempts == seen["system"] == names[:2], seen
            assert seen["vpn"] == names[2:], seen
            print("PASS excluded hotspot domain uses system DNS; Google and myip use TLS-verified DoH through SOCKS")
        except Exception:
            log.seek(0)
            print(log.read().decode())
            raise
        finally:
            process.terminate()
            process.wait(timeout=5)
            primary.close()
            socks.shutdown()
            doh.shutdown()

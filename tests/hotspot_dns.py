"""Exercise the generated DNS rules with a forwarded source and a local DNS fixture."""
import json
import os
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time

config = json.load(open(sys.argv[2]))
with socket.socket(type=socket.SOCK_DGRAM) as upstream, socket.socket(type=socket.SOCK_DGRAM) as client:
    upstream.bind(("127.0.0.1", 0))
    upstream.settimeout(8)
    client.settimeout(4)
    config["dns"]["servers"][1]["server_port"] = upstream.getsockname()[1]
    with socket.socket() as reserve:
        reserve.bind(("127.0.0.1", 0))
        port = reserve.getsockname()[1]
    config["inbounds"] = [{"type": "direct", "listen": "127.0.0.1", "listen_port": port,
                           "override_address": "172.19.0.1", "override_port": 53}]

    def respond():
        for _ in range(2):
            data, peer = upstream.recvfrom(1024)
            header = data[:2] + struct.pack("!5H", 0x8180, 1, 1, 0, 0)
            end = data.index(b"\0", 12) + 5
            upstream.sendto(header + data[12:end] + bytes.fromhex("c00c000100010000003c0004c0000201"), peer)

    threading.Thread(target=respond, daemon=True).start()
    with tempfile.NamedTemporaryFile(suffix=".json", mode="w") as file:
        json.dump(config, file)
        file.flush()
        process = subprocess.Popen([sys.argv[1], "run", "-c", file.name],
                                   env={**os.environ, "COLPAK_PROXY_ONLY": "1"})
        try:
            for _ in range(100):
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=.1):
                        break
                except OSError:
                    if process.poll() is not None:
                        raise RuntimeError("DNS test core exited")
                    time.sleep(.05)
            for name in (b"\x06yandex\x02ru", b"\x03www\x06google\x03com"):
                question = struct.pack("!6H", 123, 256, 1, 0, 0, 0) + name + bytes.fromhex("0000010001")
                client.sendto(question, ("127.0.0.1", port))
                answer = client.recv(4096)
                assert answer[:2] == question[:2] and bytes.fromhex("c0000201") in answer
            print("PASS excluded and ordinary hotspot DNS through system resolver")
        finally:
            process.terminate()
            process.wait(timeout=5)

"""Regression: native DNS transport and direct outbound must start together."""
import json, os, pathlib, subprocess, sys, tempfile, time
binary = str(pathlib.Path(sys.argv[1]).resolve())
config = {
    "log": {"level": "info"},
    "dns": {"servers": [
        {"type": "tcp", "tag": "vpn-dns", "server": "9.9.9.9", "detour": "shared-proxy"},
        {"type": "udp", "tag": "system-dns-0", "server": "194.186.191.33"}
    ], "final": "vpn-dns", "reverse_mapping": True},
    "outbounds": [
        {"type": "socks", "tag": "shared-proxy", "server": "127.0.0.1", "server_port": 10808},
        {"type": "direct", "tag": "root-direct", "domain_resolver": "system-dns-0"}
    ],
    "route": {"final": "shared-proxy"}
}
with tempfile.TemporaryDirectory() as folder:
    path = pathlib.Path(folder) / "config.json"
    path.write_text(json.dumps(config))
    with tempfile.TemporaryFile() as output:
        process = subprocess.Popen([binary, "run", "-c", str(path)], stdout=output, stderr=subprocess.STDOUT,
                                   env={**os.environ, "COLPAK_PROXY_ONLY": "1"})
        try:
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                output.seek(0)
                log = output.read().decode()
                if "sing-box started" in log:
                    print("PASS system DNS and direct outbound startup")
                    break
                if process.poll() is not None:
                    raise RuntimeError(log)
                time.sleep(0.1)
            else:
                raise RuntimeError("DNS startup timed out")
        finally:
            process.terminate()
            process.wait(timeout=5)

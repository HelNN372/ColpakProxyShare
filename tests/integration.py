"""Run Linux build of the same core against local Reality/gRPC and HY2 servers."""
import json, os, pathlib, socket, ssl, struct, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT=pathlib.Path(__file__).resolve().parent
CORE=str(pathlib.Path(sys.argv[1]).resolve())
XRAY=str(pathlib.Path(sys.argv[2]).resolve()) if len(sys.argv)>2 else None
TOKEN=b'COLPAK_PROXY_INTEGRATION_OK'
processes=[]
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200); self.send_header('Content-Length',str(len(TOKEN))); self.end_headers(); self.wfile.write(TOKEN)
    def log_message(self,*args): pass

def wait(port):
    for _ in range(100):
        try:
            with socket.create_connection(('127.0.0.1',port),timeout=.2): return
        except OSError: time.sleep(.05)
    raise AssertionError(f'port {port} not ready')

def launch(config):
    log=open(ROOT/(pathlib.Path(config).stem+'.log'),'w')
    binary=XRAY if config.startswith('xray-') else CORE
    p=subprocess.Popen([binary,'run','-c',str(ROOT/config)],stdout=log,stderr=subprocess.STDOUT,env={**os.environ,'COLPAK_PROXY_ONLY':'1'})
    processes.append((p,log));return p

def request(port,kind,good=True,https=False,authenticate=True):
    proxy=f'{kind}://127.0.0.1:{port}'
    target='https://localhost:29443/' if https else 'http://127.0.0.1:29080/'
    cmd=['curl','--silent','--show-error','--fail','--max-time','12','--noproxy','','--http1.1','--proxy',proxy,'-k',target]
    if authenticate: cmd+=['--proxy-user','tester:'+('test-password' if good else 'WRONG')]
    r=subprocess.run(cmd,capture_output=True)
    if good: assert r.returncode==0 and r.stdout==TOKEN,(proxy,r.returncode,r.stderr)
    else: assert r.returncode!=0 and TOKEN not in r.stdout,(proxy,'bad auth accepted')

def exact(s,n):
    b=b''
    while len(b)<n:
        p=s.recv(n-len(b))
        if not p: raise EOFError()
        b+=p
    return b

def udp_request(port):
    with socket.create_connection(('127.0.0.1',port),timeout=5) as tcp:
        tcp.sendall(bytes([5,1,2]));assert exact(tcp,2)==bytes([5,2])
        u=b'tester';p=b'test-password'
        tcp.sendall(bytes([1,len(u)])+u+bytes([len(p)])+p);assert exact(tcp,2)==bytes([1,0])
        tcp.sendall(bytes([5,3,0,1])+b'\0'*6)
        header=exact(tcp,4); assert header[:2]==b'\x05\x00',header
        assert header[3]==1,header
        address=socket.inet_ntoa(exact(tcp,4));udpport=struct.unpack('!H',exact(tcp,2))[0]
        if address=='0.0.0.0': address='127.0.0.1'
        with socket.socket(socket.AF_INET,socket.SOCK_DGRAM) as s:
            s.settimeout(10)
            payload=b'\0\0\0\x01'+socket.inet_aton('127.0.0.1')+struct.pack('!H',29081)+TOKEN
            s.sendto(payload,(address,udpport)); response=s.recv(2048)
            assert response.endswith(TOKEN),response

def echo():
    s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);s.bind(('127.0.0.1',29081))
    while True:
        data,addr=s.recvfrom(4096);s.sendto(data,addr)

try:
    subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-keyout',str(ROOT/'test.key'),'-out',str(ROOT/'test.crt'),'-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost','-days','1'],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    http=ThreadingHTTPServer(('127.0.0.1',29080),Handler);threading.Thread(target=http.serve_forever,daemon=True).start()
    tlsserver=ThreadingHTTPServer(('127.0.0.1',29443),Handler)
    context=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);context.minimum_version=ssl.TLSVersion.TLSv1_3
    context.load_cert_chain(ROOT/'test.crt',ROOT/'test.key');context.set_alpn_protocols(['h2','http/1.1'])
    tlsserver.socket=context.wrap_socket(tlsserver.socket,server_side=True);threading.Thread(target=tlsserver.serve_forever,daemon=True).start()
    threading.Thread(target=echo,daemon=True).start()
    # Match the test public key produced by ParserTest; exclusively local test keys.
    server={'log':{'level':'warn'},'inbounds':[
        {'type':'vless','listen':'127.0.0.1','listen_port':24443,'users':[{'uuid':'bf000d23-0752-40b4-affe-68f7707a9661'}], 'transport':{'type':'grpc','service_name':'colpak'},'tls':{'enabled':True,'server_name':'localhost','reality':{'enabled':True,'private_key':'UFYwh_2jSY7aIbHIDt--zJjaxaA0HMH91hQjOAQVHnI','short_id':['0123456789abcdef'],'handshake':{'server':'127.0.0.1','server_port':29443}}}},
        {'type':'hysteria2','listen':'127.0.0.1','listen_port':24444,'users':[{'password':'a:b+c'}],'obfs':{'type':'salamander','password':'obfssecret'},'tls':{'enabled':True,'server_name':'localhost','certificate_path':str(ROOT/'test.crt'),'key_path':str(ROOT/'test.key')}}
    ],'outbounds':[{'type':'direct','tag':'direct'}]}
    (ROOT/'server.json').write_text(json.dumps(server))
    launch('server.json');wait(24443)
    launch('reality-client.json');wait(20808)
    launch('hy2-client.json');wait(20809)
    launch('reality-open-client.json');wait(20812)
    launch('hy2-open-client.json');wait(20813)
    if XRAY:
        reality={'show':False,'dest':'127.0.0.1:29443','serverNames':['localhost'],'privateKey':'UFYwh_2jSY7aIbHIDt--zJjaxaA0HMH91hQjOAQVHnI','shortIds':['0123456789abcdef']}
        xserver={'log':{'loglevel':'info'},'inbounds':[
          {'listen':'127.0.0.1','port':24445,'protocol':'vless','settings':{'clients':[{'id':'bf000d23-0752-40b4-affe-68f7707a9661'}],'decryption':'none'},'streamSettings':{'network':'xhttp','security':'reality','realitySettings':reality,'xhttpSettings':{'path':'/xhttp','host':'localhost','mode':'auto'}}},
          {'listen':'127.0.0.1','port':24446,'protocol':'vless','settings':{'clients':[{'id':'bf000d23-0752-40b4-affe-68f7707a9661','flow':'xtls-rprx-vision'}],'decryption':'none'},'streamSettings':{'network':'tcp','security':'reality','realitySettings':reality}}
        ],'outbounds':[{'protocol':'freedom','settings':{'domainStrategy':'UseIPv4','finalRules':[{'action':'allow','ip':['127.0.0.1/32'],'port':'29080-29443'}]}}]}
        (ROOT/'xray-server.json').write_text(json.dumps(xserver));launch('xray-server.json');wait(24445);wait(24446)
        clients=[('grpc',20820),('xhttp-auto',20821),('xhttp-packet-up',20822),('xhttp-stream-up',20823),('xhttp-stream-one',20824),('tcp',20825)]
        for label,port in clients:
            launch('xray-'+label+'-client.json');wait(port)
            for kind in ['http','socks5h']:
                request(port,kind);request(port,kind,https=True);request(port,kind,good=False)
            udp_request(port)
            print(f'PASS Xray {label}: HTTP, CONNECT/TLS, SOCKS5, UDP and invalid-password rejection',flush=True)
        launch('xray-open-client.json');wait(20826)
        for kind in ['http','socks5h']:
            request(20826,kind,authenticate=False);request(20826,kind,https=True,authenticate=False)
        with socket.create_connection(('127.0.0.1',20826),timeout=5) as s:
            s.sendall(b'\x05\x01\x00');assert exact(s,2)==b'\x05\x00'
        print('PASS Xray XHTTP without auth: HTTP, CONNECT/TLS, SOCKS5 and readiness',flush=True)
    for port,label in [(20812,'VLESS Reality/gRPC without client auth'),(20813,'HY2 without client auth')]:
        for kind in ['http','socks5h']:
            request(port,kind,authenticate=False);request(port,kind,https=True,authenticate=False)
            print(f'PASS {label}: {kind}, HTTP and TLS without Proxy-Authorization',flush=True)
        with socket.create_connection(('127.0.0.1',port),timeout=5) as s:
            s.sendall(b'\x05\x01\x00');assert exact(s,2)==b'\x05\x00'
        print(f'PASS {label}: readiness negotiation without password',flush=True)
    for port,label in [(20808,'VLESS + gRPC + Reality'),(20809,'HY2 + Salamander')]:
        for kind in ['http','socks5h']:
            request(port,kind);request(port,kind,good=False);request(port,kind,https=True)
            print(f'PASS {label}: {kind}, TCP, TLS/CONNECT, invalid password rejection',flush=True)
        udp_request(port); print(f'PASS {label}: SOCKS5 UDP relay',flush=True)
    # No unauthenticated SOCKS access.
    with socket.create_connection(('127.0.0.1',20808),timeout=5) as s:
        s.sendall(b'\x05\x01\x00');assert exact(s,2)==b'\x05\xff'
    print('PASS unauthenticated SOCKS rejected',flush=True)
    # Stop the upstream server; clients must fail instead of going direct.
    processes[0][0].terminate();processes[0][0].wait(timeout=5)
    result=subprocess.run(['curl','--silent','--fail','--max-time','5','--noproxy','','--proxy','http://127.0.0.1:20808','--proxy-user','tester:test-password','http://127.0.0.1:29080/'],capture_output=True)
    assert result.returncode!=0 and TOKEN not in result.stdout
    print('PASS no direct fallback when VPN server is unavailable',flush=True)
    if XRAY:
        result=subprocess.run(['curl','--silent','--fail','--max-time','5','--noproxy','','--proxy','http://127.0.0.1:20820','--proxy-user','tester:test-password','http://127.0.0.1:29080/'],capture_output=True)
        assert result.returncode!=0 and TOKEN not in result.stdout
        print('PASS Xray no direct fallback when VPN server is unavailable',flush=True)
finally:
    for p,f in processes:
        p.terminate()
        try:p.wait(timeout=3)
        except subprocess.TimeoutExpired:p.kill();p.wait()
        f.close()

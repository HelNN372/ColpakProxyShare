"""Local MTProto FakeTLS -> SOCKS5 -> emulated Telegram DC, with no external network."""
import hashlib,hmac,os,pathlib,socket,socketserver,struct,subprocess,sys,threading,time
from cryptography.hazmat.primitives.ciphers import Cipher,algorithms,modes

ROOT=pathlib.Path(__file__).resolve().parent
BINARY=str(pathlib.Path(sys.argv[1]).resolve())
KEY=bytes(range(16));HOST=b'www.cloudflare.com';TOKEN=b'COLPAK_MTPROTO_RELAY_OK'
def exact(s,n):
    result=b''
    while len(result)<n:
        chunk=s.recv(n-len(result))
        if not chunk:raise EOFError()
        result+=chunk
    return result
def stream(key,iv):return Cipher(algorithms.AES(key),modes.CTR(iv)).encryptor()
def fakehello(key):
    sni=struct.pack('!H',len(HOST)+3)+b'\x00'+struct.pack('!H',len(HOST))+HOST
    ext=b'\x00\x00'+struct.pack('!H',len(sni))+sni
    body=b'\x03\x03'+bytes(32)+b'\x20'+os.urandom(32)+b'\x00\x02\x13\x01\x01\x00'+struct.pack('!H',len(ext))+ext
    hs=b'\x01'+len(body).to_bytes(3,'big')+body
    packet=bytearray(b'\x16\x03\x01'+struct.pack('!H',len(hs))+hs)
    digest=bytearray(hmac.new(key,packet,hashlib.sha256).digest())
    stamp=struct.pack('<I',int(time.time()))
    for i in range(4):digest[28+i]^=stamp[i]
    packet[11:43]=digest
    return bytes(packet),bytes(digest)
def record(s):
    header=exact(s,5);return header,exact(s,struct.unpack('!H',header[3:])[0])
def client(dc=2,key=KEY):
    s=socket.create_connection(('127.0.0.1',32009),timeout=3);s.settimeout(5)
    hello,random=fakehello(key);s.sendall(hello)
    records=[record(s) for _ in range(3)]
    assert [r[0][0] for r in records]==[22,20,23]
    response=bytearray(b''.join(a+b for a,b in records));digest=bytes(response[11:43]);response[11:43]=bytes(32)
    assert hmac.compare_digest(digest,hmac.new(key,random+response,hashlib.sha256).digest()),'server authentication'
    frame=bytearray(os.urandom(64));frame[0]=0x55;frame[56:60]=b'\xdd'*4;frame[60:62]=struct.pack('<h',dc)
    enc=stream(hashlib.sha256(frame[8:40]+key).digest(),frame[40:56]);rev=bytes(frame[8:56])[::-1]
    dec=stream(hashlib.sha256(rev[:32]+key).digest(),rev[32:48])
    encrypted=enc.update(bytes(frame));wire=bytes(frame[:56])+encrypted[56:]
    s.sendall(b'\x17\x03\x03'+struct.pack('!H',len(wire))+wire)
    payload=enc.update(TOKEN);s.sendall(b'\x17\x03\x03'+struct.pack('!H',len(payload))+payload)
    while True:
        header,payload=record(s)
        if header[0]==23:
            result=dec.update(payload);s.close();return result

class Socks(socketserver.BaseRequestHandler):
    def handle(self):
        s=self.request;s.settimeout(5);stage='socks greeting'
        try:
            version,count=exact(s,2);methods=exact(s,count);assert version==5
            auth=self.server.auth
            method=2 if auth else 0;assert method in methods;s.sendall(bytes([5,method]))
            if auth:
                version,n=exact(s,2);u=exact(s,n);n=exact(s,1)[0];p=exact(s,n)
                assert version==1 and u==b'test@user' and p==b'p:a ss/+%';s.sendall(b'\x01\x00')
            version,command,_,atyp=exact(s,4);assert command==1
            if atyp==1:host=socket.inet_ntoa(exact(s,4))
            elif atyp==3:host=exact(s,exact(s,1)[0]).decode()
            elif atyp==4:host=socket.inet_ntop(socket.AF_INET6,exact(s,16))
            else:raise AssertionError('address type')
            port=struct.unpack('!H',exact(s,2))[0];self.server.destinations.append((host,port));s.sendall(b'\x05\x00\x00\x01\x7f\x00\x00\x01\x00\x00')
            if host=='www.cloudflare.com':return # wrong secrets go to fronting, through SOCKS as well.
            stage='DC handshake';frame=exact(s,64);dec=stream(frame[8:40],frame[40:56]);rev=frame[8:56][::-1];enc=stream(rev[:32],rev[32:48]);plain=dec.update(frame)
            assert plain[56:60]==b'\xdd'*4;dc=struct.unpack('<h',plain[60:62])[0];self.server.dcs.append(dc)
            stage='DC payload';payload=dec.update(exact(s,len(TOKEN)));assert payload==TOKEN;stage='DC response';s.sendall(enc.update(payload))
        except (EOFError,OSError) as e:self.server.events.append((stage,type(e).__name__,str(e)))
        except BaseException as e:self.server.errors.append(repr(e))
class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address=True;daemon_threads=True

for auth in [False,True]:
    completed=False
    server=Server(('127.0.0.1',32008),Socks);server.auth=auth;server.destinations=[];server.dcs=[];server.errors=[];server.events=[]
    threading.Thread(target=server.serve_forever,daemon=True).start()
    log=open(ROOT/'mtg-bridge.log','w')
    p=subprocess.Popen([BINARY,'run',str(ROOT/('mtg-auth.toml' if auth else 'mtg-noauth.toml'))],stdout=log,stderr=subprocess.STDOUT,env={**os.environ,'COLPAK_LAN_ONLY':'1'})
    try:
        time.sleep(.3);assert p.poll() is None,'MTProto process exited'
        assert client(2)==TOKEN;assert client(-2)==TOKEN
        assert 2 in server.dcs and -2 in server.dcs
        assert not server.errors,server.errors
        print(f'PASS MTProto FakeTLS and obfuscated2 bidirectional relay via SOCKS5 (auth={auth}), media DC sign preserved',flush=True)
        before=len(server.dcs)
        try:client(key=b'\xff'*16);raise AssertionError('wrong secret accepted')
        except (EOFError,OSError):pass
        assert len(server.dcs)==before
        assert any(host=='www.cloudflare.com' for host,port in server.destinations),'fronting bypassed SOCKS'
        print('PASS wrong MTProto secret rejected; fronting also uses SOCKS5',flush=True)
        server.shutdown();server.server_close()
        try:client();raise AssertionError('relay worked without upstream')
        except (EOFError,OSError):pass
        print('PASS unavailable SOCKS upstream fails without direct fallback',flush=True)
        completed=True
    finally:
        if not completed:print('LOCAL MOCK STATE:',{'auth':auth,'destinations':server.destinations,'dcs':server.dcs,'events':server.events},flush=True)
        if server.errors:print('LOCAL MOCK ERRORS:',server.errors,flush=True)
        p.terminate()
        try:p.wait(timeout=3)
        except subprocess.TimeoutExpired:p.kill();p.wait()
        server.shutdown();server.server_close();log.close()

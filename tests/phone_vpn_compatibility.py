"""Non-root VPN test: SCM_RIGHTS TUN handoff + raw packets through gVisor -> SOCKS5."""
import array,ipaddress,json,os,pathlib,select,socket,socketserver,struct,subprocess,sys,threading,time,uuid

ROOT=pathlib.Path(__file__).resolve().parent
BINARY=str(pathlib.Path(sys.argv[1]).resolve());TOKEN=b'COLPAK_PHONE_VPN_PACKET_TEST'
def exact(s,n):
    out=b''
    while len(out)<n:
        data=s.recv(n-len(out))
        if not data:raise EOFError()
        out+=data
    return out
def checksum(data):
    if len(data)%2:data+=b'\0'
    total=sum(struct.unpack('!%dH'%(len(data)//2),data));total=(total&0xffff)+(total>>16);total=(total&0xffff)+(total>>16)
    return (~total)&0xffff
def ipv4(payload,proto,source='172.19.0.2',dest='198.51.100.7'):
    head=struct.pack('!BBHHHBBH4s4s',0x45,0,20+len(payload),1234,0,64,proto,0,socket.inet_aton(source),socket.inet_aton(dest))
    return head[:10]+struct.pack('!H',checksum(head))+head[12:]+payload
def tcp(seq,ack,flags,data=b'',src='172.19.0.2',port=43000):
    source=socket.inet_aton(src);dest=socket.inet_aton('198.51.100.7')
    head=struct.pack('!HHIIBBHHH',port,443,seq,ack,5<<4,flags,65535,0,0)
    pseudo=source+dest+struct.pack('!BBH',0,6,len(head)+len(data))
    head=head[:16]+struct.pack('!H',checksum(pseudo+head+data))+head[18:]
    return ipv4(head+data,6,src)
def recv_packet(s,proto,port,timeout=5):
    s.settimeout(timeout)
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        p=s.recv(65535)
        if p[0]>>4!=4 or p[9]!=proto:continue
        offset=(p[0]&15)*4
        if struct.unpack('!H',p[offset+2:offset+4])[0]==port:return p[offset:]
    raise TimeoutError('packet')
class Socks(socketserver.BaseRequestHandler):
    def handle(self):
        s=self.request;s.settimeout(5)
        try:
            version,n=exact(s,2);methods=exact(s,n);method=2 if self.server.auth else 0;assert version==5 and method in methods;s.sendall(bytes([5,method]))
            if self.server.auth:
                version,n=exact(s,2);user=exact(s,n);n=exact(s,1)[0];password=exact(s,n)
                assert user==b'tester' and password==b'test-password';s.sendall(b'\x01\x00')
            version,cmd,_,atyp=exact(s,4)
            if atyp==1:host=socket.inet_ntoa(exact(s,4))
            elif atyp==4:host=socket.inet_ntop(socket.AF_INET6,exact(s,16))
            elif atyp==3:host=exact(s,exact(s,1)[0]).decode()
            else:raise AssertionError('SOCKS address type')
            port=struct.unpack('!H',exact(s,2))[0]
            self.server.calls.append((cmd,host,port))
            if cmd==1:
                s.sendall(b'\x05\x00\x00\x01\x7f\x00\x00\x01\x00\x00');
                if '--hotspot-tls' in sys.argv:
                    assert port == 443
                    assert exact(s, len(hello)) == hello, 'ClientHello changed'
                    s.sendall(TOKEN)
                elif port==53:
                    query=exact(s,struct.unpack('!H',exact(s,2))[0]);kind=struct.unpack('!H',query[-4:-2])[0];assert kind==1
                    answer=query[:2]+struct.pack('!HHHHH',0x8180,1,1,0,0)+query[12:]+b'\xc0\x0c'+struct.pack('!HHIH',1,1,60,4)+socket.inet_aton('198.51.100.7')
                    s.sendall(struct.pack('!H',len(answer))+answer)
                else:
                    data=exact(s,len(TOKEN));assert data==TOKEN;s.sendall(data)
            elif cmd==3:
                with socket.socket(socket.AF_INET,socket.SOCK_DGRAM) as udp:
                    udp.bind(('127.0.0.1',0));udp.settimeout(5)
                    s.sendall(b'\x05\x00\x00\x01\x7f\x00\x00\x01'+struct.pack('!H',udp.getsockname()[1]))
                    data,peer=udp.recvfrom(4096);offset=10 if data[3]==1 else 22 if data[3]==4 else 0;assert offset and data[offset:]==TOKEN;udp.sendto(data,peer)
                    while s.recv(128):pass
            else:raise AssertionError('command')
        except (EOFError,OSError):pass
        except BaseException as e:self.server.errors.append(repr(e))
class Server(socketserver.ThreadingTCPServer):allow_reuse_address=True;daemon_threads=True

server=Server(('127.0.0.1',32808),Socks);server.auth='--no-auth' not in sys.argv;server.calls=[];server.errors=[];threading.Thread(target=server.serve_forever,daemon=True).start()
config_path=ROOT/('phone-vpn-compatible.json' if server.auth else 'phone-vpn-compatible-open.json')
allow_udp443='--udp443' in sys.argv
if allow_udp443:
    assert server.auth
    config_path=ROOT/'phone-vpn-compatible-udp443.json'
else:
    allow_udp443=False
# The separate hotspot_dns test covers production DoH, while this packet fixture
# retains its in-process SOCKS DNS responder.
if '--hotspot-tls' in sys.argv:
    import ssl
    config_path = ROOT / 'phone-vpn-split.json'
    ctx = ssl.create_default_context()
    ctx.set_alpn_protocols(['http/1.1'] + [str(i) + 'x'*200 for i in range(8)])
    out = ssl.MemoryBIO()
    client = ctx.wrap_bio(ssl.MemoryBIO(), out, server_hostname='www.example.org')
    try:
        client.do_handshake()
    except ssl.SSLWantReadError:
        pass
    hello = out.read()
    assert len(hello) > 1280
else:
    fixture_config=json.loads(config_path.read_text())
    assert fixture_config["dns"]["servers"][0]["type"]=="https"
    fixture_config["dns"]["servers"][0]={"type":"tcp","tag":"vpn-dns","server":"9.9.9.9","server_port":53,"detour":"shared-proxy"}
    config_path=ROOT/"phone-vpn-packet-fixture.json"
    config_path.write_text(json.dumps(fixture_config))
inherited='--inherited' in sys.argv
bridge=None
log=open(ROOT/'phone-vpn.log','w')
if inherited:
    # Sandbox-compatible packet test. It does NOT test Android's Unix/SCM_RIGHTS handoff.
    fake_tun=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);fake_tun.bind(('127.0.0.1',0))
    engine_tun=socket.socket(socket.AF_INET,socket.SOCK_DGRAM);engine_tun.bind(('127.0.0.1',0))
    fake_tun.connect(engine_tun.getsockname());engine_tun.connect(fake_tun.getsockname())
    p=subprocess.Popen([BINARY,str(config_path),str(engine_tun.fileno())],pass_fds=(engine_tun.fileno(),),env={**os.environ,'COLPAK_PROXY_ONLY':'1'},stdout=subprocess.PIPE,stderr=log)
else:
    name='colpak.test.'+uuid.uuid4().hex;bridge=socket.socket(socket.AF_UNIX,socket.SOCK_STREAM);bridge.bind('\0'+name);bridge.listen(1);bridge.settimeout(8)
    fake_tun,engine_tun=socket.socketpair(socket.AF_UNIX,socket.SOCK_DGRAM)
    p=subprocess.Popen([BINARY,'run','-c',str(config_path)],env={**os.environ,'COLPAK_PROXY_ONLY':'1','COLPAK_TUN_FD_SOCKET':name},stdout=log,stderr=subprocess.STDOUT)
try:
    if inherited:
        assert select.select([p.stdout],[],[],10)[0],'stack start timeout'
        assert p.stdout.readline().strip()==b'COLPAK_READY','stack failed to start'
        print('PASS gVisor stack with inherited unprivileged test packet descriptor; Android SCM_RIGHTS handoff untested',flush=True)
    else:
        peer,_=bridge.accept();peer.settimeout(8)
        peer.sendmsg([b'T'],[(socket.SOL_SOCKET,socket.SCM_RIGHTS,array.array('i',[engine_tun.fileno()]))])
        engine_tun.close();assert exact(peer,1)==b'R';peer.close();bridge.close()
        print('PASS Android-style private TUN descriptor handoff and stack readiness without root',flush=True)
    if '--hotspot-tls' in sys.argv:
        for port, (delay, size) in enumerate(((0.025,1200),(0.45,1200),(0.025,1460),(0.45,1460)), 43100):
            def send(seq, ack, flags, payload=b''):
                fake_tun.send(tcp(seq, ack, flags, payload, '10.140.231.52', port))
            send(1000, 0, 2)
            syn = recv_packet(fake_tun, 6, port)
            assert syn[13] & 0x12 == 0x12
            ack = (struct.unpack('!I', syn[4:8])[0]+1) % (2**32)
            send(1001, ack, 0x10)
            for i in range(0, len(hello), size):
                send(1001+i, ack, 0x18, hello[i:i+size])
                if i == 0:
                    time.sleep(delay)
            received = b''
            for _ in range(20):
                reply = recv_packet(fake_tun, 6, port)
                assert not server.errors, server.errors
                received += reply[(reply[12] >> 4)*4:]
                if received == TOKEN:
                    break
            assert received == TOKEN, received
            print('PASS segmented hotspot ClientHello', len(hello), 'bytes, packet', size+40, 'delay', delay)
        sys.exit(0)
    def query(kind,number):
        return struct.pack('!HHHHHH',number,0x0100,1,0,0,0)+b'\x04test\x07example\x00'+struct.pack('!HH',kind,1)
    for kind,number in [(1,100),(28,101),(65,102)]:
        data=query(kind,number);udp=struct.pack('!HHHH',42000,53,8+len(data),0)+data;fake_tun.send(ipv4(udp,17))
        response=recv_packet(fake_tun,17,42000)[8:];assert response[:2]==struct.pack('!H',number)
        assert struct.unpack('!H',response[6:8])[0]==(1 if kind==1 else 0)
    assert server.calls==[(1,'9.9.9.9',53)],server.calls
    print('PASS DNS A over SOCKS TCP; AAAA/HTTPS return empty without bypass',flush=True)
    before=list(server.calls)
    udp=struct.pack('!HHHH',42002,443,8+len(TOKEN),0)+TOKEN;fake_tun.send(ipv4(udp,17));fake_tun.settimeout(2)
    if allow_udp443:
        assert recv_packet(fake_tun,17,42002)[8:]==TOKEN
        assert any(cmd==3 for cmd,_,_ in server.calls)
        before=list(server.calls)
        print('PASS IPv4 UDP/443 round trip through shared SOCKS5 with compatibility mode still active',flush=True)
    else:
        rejection=fake_tun.recv(65535)
        assert rejection[0]>>4==4 and rejection[9]==1 and rejection[(rejection[0]&15)*4]==3,'QUIC must receive ICMP rejection rather than silently time out'
        print('PASS UDP/443 receives immediate ICMP unreachable for TCP fallback',flush=True)
    source6=socket.inet_pton(socket.AF_INET6,'fdfe:dcba:9876::2');dest6=socket.inet_pton(socket.AF_INET6,'2001:db8::7')
    udp6=struct.pack('!HHHH',42003,1234,8+len(TOKEN),0)+TOKEN
    pseudo=source6+dest6+struct.pack('!I',len(udp6))+b'\x00\x00\x00\x11';udp6=udp6[:6]+struct.pack('!H',checksum(pseudo+udp6))+udp6[8:]
    fake_tun.send(struct.pack('!IHBB',6<<28,len(udp6),17,64)+source6+dest6+udp6);time.sleep(.25)
    assert server.calls==before,server.calls
    print('PASS non-DNS IPv6 rejected inside TUN',flush=True)
    udp=struct.pack('!HHHH',42004,1234,8+len(TOKEN),0)+TOKEN;fake_tun.send(ipv4(udp,17));assert recv_packet(fake_tun,17,42004)[8:]==TOKEN
    print('PASS other IPv4 UDP remains available',flush=True)
    fake_tun.send(tcp(1000,0,2));reply=recv_packet(fake_tun,6,43000)
    _,_,seq,ack,offset,flags,_,_,_=struct.unpack('!HHIIBBHHH',reply[:20]);assert flags&0x12==0x12 and ack==1001
    fake_tun.send(tcp(1001,seq+1,0x10));fake_tun.send(tcp(1001,seq+1,0x18,TOKEN))
    data=b''
    for _ in range(20):
        reply=recv_packet(fake_tun,6,43000);offset=(reply[12]>>4)*4
        if len(reply)>offset:data+=reply[offset:]
        if TOKEN in data:break
    assert TOKEN in data
    assert not server.errors,server.errors
    assert any(cmd==1 and host=='198.51.100.7' for cmd,host,port in server.calls)
    assert any(cmd==3 for cmd,host,port in server.calls)
    print('PASS TCP SYN/ACK/data through VPN TUN -> same SOCKS5 port; no additional proxy listener',flush=True)
finally:
    p.terminate()
    try:p.wait(timeout=3)
    except subprocess.TimeoutExpired:p.kill();p.wait()
    fake_tun.close();engine_tun.close()
    if bridge is not None:bridge.close()
    server.shutdown();server.server_close();log.close()

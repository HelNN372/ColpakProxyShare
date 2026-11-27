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
def tcp(seq,ack,flags,data=b''):
    source=socket.inet_aton('172.19.0.2');dest=socket.inet_aton('198.51.100.7')
    head=struct.pack('!HHIIBBHHH',43000,443,seq,ack,5<<4,flags,65535,0,0)
    pseudo=source+dest+struct.pack('!BBH',0,6,len(head)+len(data))
    head=head[:16]+struct.pack('!H',checksum(pseudo+head+data))+head[18:]
    return ipv4(head+data,6)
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
                s.sendall(b'\x05\x00\x00\x01\x7f\x00\x00\x01\x00\x00');data=exact(s,len(TOKEN));assert data==TOKEN;s.sendall(data)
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
config_path=ROOT/('phone-vpn.json' if server.auth else 'phone-vpn-open.json')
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
    udp=struct.pack('!HHHH',42000,53,8+len(TOKEN),0)+TOKEN;fake_tun.send(ipv4(udp,17))
    response=recv_packet(fake_tun,17,42000);assert response[8:]==TOKEN
    print(f'PASS IPv4 UDP/DNS packets through VPN TUN -> existing shared SOCKS5 (auth={server.auth}) -> response',flush=True)
    source6=socket.inet_pton(socket.AF_INET6,'fdfe:dcba:9876::2');dest6=socket.inet_pton(socket.AF_INET6,'2001:db8::7')
    udp6=struct.pack('!HHHH',42001,53,8+len(TOKEN),0)+TOKEN
    pseudo=source6+dest6+struct.pack('!I',len(udp6))+b'\x00\x00\x00\x11'
    udp6=udp6[:6]+struct.pack('!H',checksum(pseudo+udp6))+udp6[8:]
    fake_tun.send(struct.pack('!IHBB',6<<28,len(udp6),17,64)+source6+dest6+udp6)
    fake_tun.settimeout(5)
    while True:
        packet=fake_tun.recv(65535)
        if packet[0]>>4==6 and packet[6]==17 and struct.unpack('!H',packet[42:44])[0]==42001:break
    assert packet[48:]==TOKEN
    print('PASS IPv6 UDP/DNS packets through the same VPN/SOCKS5 path',flush=True)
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

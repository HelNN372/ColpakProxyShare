import ru.colpak.share.*;
import com.google.zxing.*;
import com.google.zxing.common.*;
public final class ProxyQrTest {
    public static void main(String[] args)throws Exception{
        String secret="ee"+"0123456789abcdef0123456789abcdef"+"7777772e636c6f7564666c6172652e636f6d";
        int count=0;
        for(String ip:new String[]{"192.168.43.1","10.146.108.201","172.20.10.1"})for(int port:new int[]{10809,65535})for(int size:new int[]{280,400,768}){
            String link=MTProtoConfig.link(ip,port,secret);BitMatrix matrix=ProxyQr.encode(link,size);int w=matrix.getWidth(),h=matrix.getHeight();int[] pixels=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=matrix.get(x,y)?0xff000000:0xffffffff;
            String restored=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,pixels)))).getText();
            if(!link.equals(restored))throw new AssertionError("QR did not preserve MTProto endpoint and secret");
            if(matrix.get(0,0))throw new AssertionError("Missing quiet zone");count++;
        }
        System.out.println("PASS "+count+" MTProto QR encode/decode round trips across LAN addresses, ports and display sizes");
    }
}

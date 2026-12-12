"""Exercise the Android root worker with simulated interfaces and no privileged commands."""
from pathlib import Path
import tempfile
import subprocess

source = Path("app/src/root/java/ru/colpak/share/RootShare.java").read_text()
start = source.index("    private static String hotspot()")
end = source.index("    static synchronized void start()", start)
source = source[:start] + """
    static volatile boolean hotspotOn;
    static String hotspot() { return hotspotOn ? "ap0" : null; }
    static String tun() throws IOException { throw new IOException("fixture stopped before su"); }
""" + source[end:]
fixture = """
package ru.colpak.share;
import java.net.InetAddress;
import java.util.List;
import java.util.function.BooleanSupplier;

class PhoneVpnService { static volatile boolean running=true, handlesDns=true; }
class PhoneVpnConfig { static final String TUN_DNS="172.19.0.1"; }
class ProxyService {
    static volatile boolean running=true;
    static volatile int attempts;
    static void diagnostic(String message){
        if(message.equals("Запрашиваем root…")) attempts++;
    }
}
class ClientLimits {
    static String status,applied;
    static void reset(){}
    static void stopPortal(){}
    static void startPortal(InetAddress address){}
    static String desired(List<DeviceStats.Client> clients){return "";}
}
class LifecycleTest {
    static void await(BooleanSupplier condition)throws Exception{
        long end=System.nanoTime()+5000000000L;
        while(!condition.getAsBoolean()){
            if(System.nanoTime()>end)throw new AssertionError(RootShare.status);
            Thread.sleep(10);
        }
    }
    public static void main(String[] args)throws Exception{
        try{
            RootShare.start();
            await(()->RootShare.status.startsWith("Ожидание"));
            RootShare.stop();
            RootShare.start();
            await(()->RootShare.status.startsWith("Ожидание"));
            RootShare.start();
            RootShare.hotspotOn=true;
            await(()->RootShare.status.contains("fixture stopped"));
            Thread.sleep(2200);
            if(ProxyService.attempts!=1)throw new AssertionError("duplicate attempt");
            RootShare.hotspotOn=false;
            RootShare.start();
            await(()->RootShare.status.startsWith("Ожидание"));
            RootShare.stop();
            RootShare.hotspotOn=true;
            Thread.sleep(2200);
            if(ProxyService.attempts!=1)throw new AssertionError("manual stop ignored");
            RootShare.start();
            await(()->ProxyService.attempts==2);
            System.out.println("PASS delayed hotspot, rapid restart, manual stop, no repeated root request");
        }finally{RootShare.stop();}
    }
}
"""
with tempfile.TemporaryDirectory() as folder:
    base = Path(folder)
    (base / "RootShare.java").write_text(source)
    (base / "LifecycleTest.java").write_text(fixture)
    (base / "SystemClock.java").write_text(
        "package android.os; public class SystemClock { public static long elapsedRealtime(){return System.nanoTime()/1000000;} }")
    subprocess.run(["javac", "-d", folder, "app/src/main/java/ru/colpak/share/DeviceStats.java",
                    *map(str, base.glob("*.java"))], check=True)
    subprocess.run(["java", "-cp", folder, "ru.colpak.share.LifecycleTest"], check=True, timeout=25)

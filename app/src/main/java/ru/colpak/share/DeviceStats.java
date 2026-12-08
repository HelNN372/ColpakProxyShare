package ru.colpak.share;
import java.util.*;
/** Thread-safe snapshots of scoped IPv4 FORWARD counters, per root session. */
final class DeviceStats {
    static final class Client {
        final String ip,mac,state; final long up,down,upSpeed,downSpeed;
        boolean recent(){return "REACHABLE".equals(state)||"DELAY".equals(state)||"PROBE".equals(state)||upSpeed>0||downSpeed>0;}
        Client(String ip,String mac,String state,long up,long down,long us,long ds){this.ip=ip;this.mac=mac;this.state=state;this.up=up;this.down=down;upSpeed=us;downSpeed=ds;}
    }
    private final TreeMap<String,Client> clients=new TreeMap<>();
    private final Map<String,String[]> neighbors=new HashMap<>();
    private final Map<String,long[]> counts=new HashMap<>();
    private long last,revision; synchronized long revision(){return revision;} private boolean ready,collecting,active;
    synchronized void reset(){clients.clear();neighbors.clear();counts.clear();last=0;ready=false;collecting=false;active=true;}
    synchronized void stop(){active=false;collecting=false;}
    synchronized boolean active(){return active;}
    synchronized boolean ready(){return ready;}
    synchronized List<Client> snapshot(){return new ArrayList<>(clients.values());}
    synchronized boolean accept(String line){
        if(!line.startsWith("CP_"))return false;
        if(!active)return true;
        if(line.equals("CP_BEGIN")){neighbors.clear();counts.clear();collecting=true;return true;}
        if(line.equals("CP_ERROR")){ready=false;collecting=false;return true;}
        if(!collecting)return true;
        String[] a=line.split("\\s+");
        if(line.equals("CP_END")){
            long now=System.nanoTime();double dt=last==0?0:(now-last)/1e9;last=now;
            Set<String> ips=new TreeSet<>(clients.keySet());ips.addAll(neighbors.keySet());ips.addAll(counts.keySet());
            for(String ip:ips){Client old=clients.get(ip);String[] info=neighbors.get(ip);long[] b=counts.get(ip);long u=b==null?(old==null?0:old.up):b[0],d=b==null?(old==null?0:old.down):b[1];boolean changed=old!=null&&info!=null&&!old.mac.equals("?")&&!info[0].equals("?")&&!old.mac.equals(info[0]);
                clients.put(ip,new Client(ip,info==null?(old==null?"?":old.mac):info[0],info==null?"нет в ARP":info[1],u,d,dt>0&&old!=null&&!changed?Math.max(0,(long)((u-old.up)/dt)):0,dt>0&&old!=null&&!changed?Math.max(0,(long)((d-old.down)/dt)):0));}
            ready=true;collecting=false;revision++;return true;
        }
        if(a.length>=3&&a[0].equals("CP_NEIGH")){String mac="?";for(int i=2;i+1<a.length;i++)if(a[i].equals("lladdr"))mac=a[i+1];if(!mac.equals("?"))neighbors.put(a[1],new String[]{mac,a[a.length-1]});}
        else if(a.length==3&&(a[0].equals("CP_UP")||a[0].equals("CP_DOWN")))try{String ip=a[1].split("/")[0];long[] b=counts.get(ip);if(b==null){b=new long[2];counts.put(ip,b);}b[a[0].equals("CP_UP")?0:1]=Long.parseLong(a[2]);}catch(NumberFormatException ignored){}
        return true;
    }
}

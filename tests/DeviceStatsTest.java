package ru.colpak.share;
public final class DeviceStatsTest {
    public static void main(String[] args){
        DeviceStats s=new DeviceStats();s.reset();
        for(String l:new String[]{"CP_BEGIN","CP_NEIGH 10.225.200.45 lladdr aa:bb:cc:dd:ee:ff REACHABLE","CP_UP 10.225.200.45/32 123","CP_DOWN 10.225.200.45 456","CP_END"})s.accept(l);
        DeviceStats.Client c=s.snapshot().get(0);
        if(!s.ready()||c.up!=123||c.down!=456||!c.mac.equals("aa:bb:cc:dd:ee:ff"))throw new AssertionError();
        s.stop();s.accept("CP_BEGIN");if(s.active()||s.snapshot().size()!=1)throw new AssertionError();
        s.reset();if(!s.snapshot().isEmpty())throw new AssertionError();
        System.out.println("DeviceStatsTest passed");
    }
}
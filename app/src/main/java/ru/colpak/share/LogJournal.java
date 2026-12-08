package ru.colpak.share;

import java.util.*;

final class LogJournal {
    static final String[] FILTERS={"Все","Ошибки","Предупреждения","Информация","VPN / Proxy","Напрямую / Direct","DNS","Root","Telegram","Broken pipe","Endpoint not connected","Timeout / отказ"};
    private static final long DAY=86400000L;
    private final ArrayDeque<Entry> entries=new ArrayDeque<>();
    private int chars;
    private static class Entry {
        final long time; final String line;
        Entry(long time,String line){this.time=time;this.line=line;}
    }
    synchronized void add(String line){
        long now=System.currentTimeMillis();
        for(String part:line.split("\\r?\\n")){
            if(part.length()>16000)part=part.substring(0,16000);
            entries.addLast(new Entry(now,part));chars+=part.length()+1;revision++;
        }
        prune(now-DAY);
        while(entries.size()>5000||chars>500000)removeFirst();
    }
    private void removeFirst(){chars-=entries.removeFirst().line.length()+1;revision++;}
    private void prune(long cutoff){while(!entries.isEmpty()&&entries.peekFirst().time<cutoff)removeFirst();}
    synchronized void clear(){entries.clear();chars=0;revision++;}
    synchronized void clearOlder(long age){prune(System.currentTimeMillis()-age);}
    synchronized String snapshot(int filter,String query){
        prune(System.currentTimeMillis()-DAY);
        String needle=query.toLowerCase(Locale.ROOT).trim();
        StringBuilder out=new StringBuilder();
        for(Entry e:entries){
            String l=e.line.toLowerCase(Locale.ROOT);
            if(l.contains(needle)&&matches(l,filter))out.append(e.line).append('\n');
        }
        return out.toString();
    }
    static final class Preview {
        final List<String> lines; final int total; final long revision;
        Preview(List<String> lines,int total,long revision){this.lines=lines;this.total=total;this.revision=revision;}
    }
    private long revision;
    synchronized long revision(){return revision;}
    Preview preview(int filter,String query){
        Entry[] copy;long rev;
        synchronized(this){prune(System.currentTimeMillis()-DAY);copy=entries.toArray(new Entry[0]);rev=revision;}
        String needle=query.toLowerCase(Locale.ROOT).trim();
        ArrayList<String> latest=new ArrayList<>();int total=0,chars=0;
        for(int i=copy.length-1;i>=0;i--){
            String line=copy[i].line,lower=line.toLowerCase(Locale.ROOT);
            if(!lower.contains(needle)||!matches(lower,filter))continue;
            total++;
            if(latest.size()>=250||chars>=48000)continue;
            int room=48000-chars;
            if(line.length()>room)line=line.substring(0,Math.max(0,room-1))+"…";
            latest.add(line);chars+=line.length()+1;
        }
        Collections.reverse(latest);
        return new Preview(latest,total,rev);
    }
    static boolean matches(String l,int f){
        boolean err=l.contains("error")||l.contains("fatal")||l.contains("failed")||l.contains("ошиб")||l.contains("broken pipe")||l.contains("endpoint not connected")||l.contains("permission denied")||l.contains("не удалось");
        boolean warn=l.contains("warning")||l.contains("warn[")||l.contains("предупреждение");
        switch(f){
            case 1:return err;
            case 2:return warn;
            case 3:return !err&&!warn;
            case 4:return l.contains("[upstream]")||l.contains("-> upstream]")||l.contains("proxy/vless")||l.contains("outbound/hysteria");
            case 5:return l.contains("happ-direct")||l.contains("proxy/freedom")||l.contains("outbound/direct")||l.contains("-> direct]");
            case 6:return l.contains("dns")||l.contains(":53");
            case 7:return l.contains("root");
            case 8:return l.contains("telegram")||l.contains("mtproto")||l.contains("t.me:")||l.contains("149.154.")||l.contains("91.108.");
            case 9:return l.contains("broken pipe");
            case 10:return l.contains("endpoint not connected");
            case 11:return l.contains("timeout")||l.contains("timed out")||l.contains("connection refused")||l.contains("deadline exceeded");
            default:return true;
        }
    }
}

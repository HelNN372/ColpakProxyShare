package ru.colpak.share;
public final class LogJournalTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        LogJournal j=new LogJournal();
        j.add("taking detour [happ-direct] for [tcp:yandex.ru:443]");
        j.add("taking detour [upstream] for [tcp:google.com:443]");
        j.add("ERROR[0080] endpoint not connected");
        j.add("failed: broken pipe");
        j.add("WARN[1] DNS timeout");
        check(j.snapshot(5,"yandex").contains("happ-direct"));
        check(j.snapshot(4,"google").contains("upstream"));
        check(j.snapshot(1,"").contains("broken pipe"));
        check(j.snapshot(10,"").contains("endpoint not connected"));
        check(j.snapshot(2,"").contains("timeout"));
        check(j.snapshot(6,"").contains("DNS"));
        check(j.preview(5,"YANDEX").total==1);
        long rev=j.revision();j.clear();check(j.revision()>rev);check(j.snapshot(0,"").isEmpty());
        for(int i=0;i<5100;i++)j.add("line "+i);
        check(j.snapshot(0,"").split("\\n").length==5000);
        LogJournal.Preview v=j.preview(0,"");
        check(v.total==5000);check(v.lines.size()==250);
        check(v.lines.get(0).equals("line 4850"));check(v.lines.get(249).equals("line 5099"));
        check(j.preview(0,"line 100").total>0);
        j.clear();check(j.preview(0,"").lines.isEmpty());
        System.out.println("LogJournalTest passed");
    }
}

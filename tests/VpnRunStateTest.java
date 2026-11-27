import ru.colpak.share.VpnRunState;

public class VpnRunStateTest {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        VpnRunState state=new VpnRunState();
        long old=state.start();check(state.ready(old));
        state.stop();check(!state.ready(old)); // queued readiness after Stop must be ignored
        try{state.start();throw new AssertionError("Restart overlapped teardown");}catch(IllegalStateException expected){}
        check(state.finished(old));check(!state.ready(old));
        long active=state.start();check(state.ready(active));
        check(!state.finished(old));check(state.ready(active)); // obsolete completion cannot stop new run
        state.stop();state.stop();check(!state.ready(active));check(state.finished(active));
        // Repeated reconnect, cancellation during startup, and native exit before Ready.
        for(int i=0;i<1000;i++){
            long id=state.start();
            if(i%2==0){state.stop();check(!state.ready(id));}
            check(state.finished(id));check(!state.ready(id));check(!state.finished(id));
        }
        System.out.println("PASS: repeated reconnect, stop during startup, late Ready, obsolete completion, duplicate Stop/finish");
    }
}

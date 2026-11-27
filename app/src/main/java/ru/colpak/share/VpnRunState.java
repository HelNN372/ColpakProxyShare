package ru.colpak.share;

/** Main-thread lifecycle gate. A cancelled or obsolete worker cannot publish readiness. */
public final class VpnRunState {
    private long generation;
    private boolean active,cancelled;
    public long start(){if(active)throw new IllegalStateException("Previous VPN has not finished");active=true;cancelled=false;return ++generation;}
    public void stop(){if(active)cancelled=true;}
    public boolean ready(long id){return active && !cancelled && id==generation;}
    public boolean finished(long id){if(!active || id!=generation)return false;active=false;return true;}
}

package org.telegram.messenger;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** One explicit finite foreground job; no persistence, retries or background restart. */
public final class NiagramTextRepeater {
    public static final int MAX_COUNT = 10000;
    public static final long MIN_DELAY_MS = 1000, MAX_DELAY_MS = 86400000;
    private static final long GUARD_MS = 250, ACK_TIMEOUT_MS = 30000;
    private static final AtomicReference<NiagramTextRepeater> ACTIVE = new AtomicReference<>();
    public interface Cancel { void cancel(); }
    public interface Clock { long now(); Cancel post(long delay, Runnable runnable); }
    public interface Completion { void complete(boolean success); }
    public interface Sender { Cancel send(BooleanSupplier current, Completion completion); }
    public interface Listener { void changed(int accepted, int total, boolean running, String reason); }
    private final Clock clock;
    private final BooleanSupplier scope;
    private final Sender sender;
    private final Listener listener;
    private Cancel wake, pending;
    private long generation, due, awaitingSince, attemptSerial, activeAttempt, completedAttempt;
    private int accepted, total;
    private long delay;
    private boolean running, awaiting;

    public NiagramTextRepeater(Clock clock, BooleanSupplier scope, Sender sender, Listener listener) {
        if (clock == null || scope == null || sender == null || listener == null) throw new IllegalArgumentException("Repeat collaborators");
        this.clock=clock;this.scope=scope;this.sender=sender;this.listener=listener;
    }
    public void start(int count, long delayMillis) {
        if(count<1 || count>MAX_COUNT || delayMillis<MIN_DELAY_MS || delayMillis>MAX_DELAY_MS)
            throw new IllegalArgumentException("Repeat count/delay");
        stop("replaced");
        NiagramTextRepeater prior=ACTIVE.getAndSet(this);
        if(prior!=null && prior!=this) prior.stop("replaced");
        synchronized(this) {
            total=count;delay=delayMillis;accepted=0;running=true;awaiting=false;due=clock.now();generation++;
            schedule(0);changed("started");
        }
    }
    public synchronized boolean isRunning(){return running;}
    private boolean scopeAlive() { try{return scope.getAsBoolean();}catch(RuntimeException error){return false;} }
    private synchronized boolean current(long token,long attempt){return running && generation==token && awaiting && activeAttempt==attempt && scopeAlive();}
    private void changed(String reason){listener.changed(accepted,total,running,reason);}
    private void schedule(long millis){
        if(wake!=null)wake.cancel();final long token=generation;
        wake=clock.post(millis,()->tick(token));
    }
    private void tick(long token) {
        final long attempt;
        synchronized(this) {
            if(!running || token!=generation)return;
            wake=null;
            if(!scopeAlive()){stop("context");return;}
            long now=clock.now();
            if(awaiting){if(now-awaitingSince>=ACK_TIMEOUT_MS){stop("timeout");return;}schedule(GUARD_MS);return;}
            if(now<due){schedule(Math.min(GUARD_MS,due-now));return;}
            awaiting=true;awaitingSince=now;attempt=activeAttempt=++attemptSerial;schedule(GUARD_MS);
        }
        Cancel submitted;
        try{submitted=sender.send(()->current(token,attempt),success->completed(token,attempt,success));}
        catch(RuntimeException error){completed(token,attempt,false);return;}
        synchronized(this) {
            if(running && token==generation && awaiting && activeAttempt==attempt)pending=submitted;
            else if(completedAttempt!=attempt){if(submitted!=null)submitted.cancel();}
            // A synchronous successful completion already released this attempt.
        }
    }
    private synchronized void completed(long token,long attempt, boolean success) {
        if(!running || token!=generation || !awaiting || activeAttempt!=attempt)return;
        completedAttempt=attempt;activeAttempt=0;awaiting=false;pending=null;
        if(!success){stop("error");return;}
        accepted++;
        if(accepted>=total){stop("complete");return;}
        due=clock.now()+delay;schedule(Math.min(GUARD_MS,delay));changed("accepted");
    }
    public synchronized void stop(String reason) {
        if(!running && wake==null && pending==null)return;
        running=false;awaiting=false;activeAttempt=0;generation++;
        Cancel timer=wake,send=pending;wake=null;pending=null;
        if(timer!=null)timer.cancel();
        ACTIVE.compareAndSet(this,null);
        if(send!=null)send.cancel();
        changed(reason);
    }
}

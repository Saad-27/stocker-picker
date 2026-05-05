public class TickClock {
    private final long tickMs; 
    private final long startMs;  

    public TickClock(long tickMs) {
        this.tickMs  = tickMs;
        this.startMs = System.currentTimeMillis();
    }

    public long getTick() {
        return (System.currentTimeMillis() - startMs) / tickMs;
    }

    // Block the calling thread for the given number of ticks.
    public void sleep(long ticks) throws InterruptedException {
        if (ticks <= 0) return;
        Thread.sleep(ticks * tickMs);
    }
}

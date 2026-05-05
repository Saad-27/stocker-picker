import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;

public class TrolleyPool {
    private final Semaphore semaphore;
    private final LinkedBlockingQueue<Trolley> available;

    public TrolleyPool(int k) {
        semaphore  = new Semaphore(k, true); 
        available  = new LinkedBlockingQueue<>(k);
        for (int i = 1; i <= k; i++) {
            available.offer(new Trolley(i));
        }
    }

    /**
     * Acquire a trolley, blocking until one is free
     * Returns an empty one
     */
    public Trolley acquire() throws InterruptedException {
        semaphore.acquire(); // blocks here if all K are in use
        return available.take();  
    }

    public void release(Trolley trolley) {
        if (!trolley.isEmpty()) {
            throw new IllegalStateException(
                "Trolley " + trolley.id + " released with remaining_load=" + trolley.getTotalLoad());
        }
        available.offer(trolley);
        semaphore.release();
    }

    public int available() { return semaphore.availablePermits(); }
}

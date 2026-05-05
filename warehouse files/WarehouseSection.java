import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class WarehouseSection {

    public final SectionType type;
    private final int capacity;
    private int count;

    private final ReentrantLock lock = new ReentrantLock(true); // fair
    private final Condition stateChanged = lock.newCondition();
    private boolean stockerActive = false;

    private final AtomicInteger waitingPickerCount = new AtomicInteger(0);

    public WarehouseSection(SectionType type, int capacity, int initialCount) {
        this.type     = type;
        this.capacity = capacity;
        this.count    = Math.min(initialCount, capacity);
    }


    public void acquireForStocking() throws InterruptedException {
        lock.lock();
        try {
            while (stockerActive) stateChanged.await();
            stockerActive = true;
        } finally {
            lock.unlock();
        }
    }


    public boolean tryStockOne() {
        lock.lock();
        try {
            if (count >= capacity) return false;
            count++;
            return true;
        } finally {
            lock.unlock();
        }
    }

    public void releaseStocking() {
        lock.lock();
        try {
            stockerActive = false;
            stateChanged.signalAll(); // wake pickers who can now see the new boxes
        } finally {
            lock.unlock();
        }
    }

    /**
     * Wait until a box is available AND no stocker is active, then remove one box
     *
     * @param pickStartTick the tick at which pick_start was logged 
     * @return ticks waited 
     */
    public long waitAndPickOne(TickClock clock, long pickStartTick) throws InterruptedException {
        waitingPickerCount.incrementAndGet();
        lock.lock();
        try {
            while (stockerActive || count == 0) {
                stateChanged.await();
            }
            count--;
            stateChanged.signalAll(); // signal stocker that space freed up
            return clock.getTick() - pickStartTick;
        } finally {
            waitingPickerCount.decrementAndGet();
            lock.unlock();
        }
    }


    public int getCount() {
        lock.lock();
        try { return count; } finally { lock.unlock(); }
    }

    public int getCapacity() { return capacity; }

    public int getWaitingPickerCount() { return waitingPickerCount.get(); }

    public boolean isStockerActive() {
        lock.lock();
        try { return stockerActive; } finally { lock.unlock(); }
    }
}

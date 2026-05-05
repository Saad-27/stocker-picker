import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class StagingArea {

    private final Map<SectionType, Integer> boxes = new EnumMap<>(SectionType.class);
    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition hasBoxes = lock.newCondition();

    public StagingArea() {
        for (SectionType s : SectionType.values()) boxes.put(s, 0);
    }

    public void addDelivery(Map<SectionType, Integer> delivery) {
        lock.lock();
        try {
            for (Map.Entry<SectionType, Integer> e : delivery.entrySet()) {
                if (e.getValue() > 0) boxes.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            hasBoxes.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Take up to maxLoad boxes, loading priority sections first.
     * Blocks until at least one box is available.
     * Only one stocker executes this at a time.
     */
    public Map<SectionType, Integer> takeBoxes(int maxLoad,
            java.util.List<SectionType> priorityOrder) throws InterruptedException {
        lock.lock();
        try {
            while (totalBoxes() == 0) hasBoxes.await();

            java.util.List<SectionType> order = new java.util.ArrayList<>(priorityOrder);
            for (SectionType s : SectionType.values()) {
                if (!order.contains(s)) order.add(s);
            }

            Map<SectionType, Integer> taken = new EnumMap<>(SectionType.class);
            int remaining = maxLoad;
            for (SectionType s : order) {
                if (remaining == 0) break;
                int available = boxes.getOrDefault(s, 0);
                if (available > 0) {
                    int take = Math.min(available, remaining);
                    taken.put(s, take);
                    boxes.put(s, available - take);
                    remaining -= take;
                }
            }
            return taken;
        } finally {
            lock.unlock();
        }
    }

    private int totalBoxes() {
        return boxes.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int getTotalBoxes() {
        lock.lock();
        try { return totalBoxes(); } finally { lock.unlock(); }
    }
}
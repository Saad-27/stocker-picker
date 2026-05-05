import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class EventLogger {
    private final TickClock clock;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    private volatile boolean running = true;
    private final Thread writer;

    public EventLogger(TickClock clock) {
        this.clock = clock;
        writer = new Thread(() -> {
            while (running || !queue.isEmpty()) {
                try {
                    String line = queue.poll(100, TimeUnit.MILLISECONDS);
                    if (line != null) System.out.println(line);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "LOG");
        writer.setDaemon(true);
        writer.start();
    }

    /**
     * Log an event.
     * @param tid    thread identifier 
     * @param fields additional key=value pairs as a single string
     */
    public void log(String tid, String fields) {
        String line = "tick=" + clock.getTick() + " tid=" + tid + " " + fields;
        queue.offer(line);
    }

    public void stop() { running = false; }

    public void flush() throws InterruptedException {
        while (!queue.isEmpty()) Thread.sleep(50);
    }
}

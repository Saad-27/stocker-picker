import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;


public class StatsCollector {

    private final AtomicLong totalPicks          = new AtomicLong(0);
    private final AtomicLong totalPickWaitTicks  = new AtomicLong(0);
    private final AtomicLong maxPickWaitTicks    = new AtomicLong(0);

    private final AtomicLong totalDeliveries     = new AtomicLong(0);
    private final AtomicLong totalBoxesDelivered = new AtomicLong(0);
    private final AtomicLong totalBoxesStocked   = new AtomicLong(0);


    private final ConcurrentHashMap<String, AtomicLong> stockerWorkTicks =
        new ConcurrentHashMap<>();

    // for CSV output
    private String strategy;
    private int numStockers;
    private int numPickers;
    private int sectionCapacity;

    public void configure(String strategy, int numStockers, int numPickers, int sectionCapacity) {
        this.strategy = strategy;
        this.numStockers = numStockers;
        this.numPickers = numPickers;
        this.sectionCapacity = sectionCapacity;
    }

    public void recordPick(long waitTicks) {
        totalPicks.incrementAndGet();
        totalPickWaitTicks.addAndGet(waitTicks);
        long cur;
        do {
            cur = maxPickWaitTicks.get();
        } while (waitTicks > cur && !maxPickWaitTicks.compareAndSet(cur, waitTicks));
    }

    public void recordDelivery(int boxes) {
        totalDeliveries.incrementAndGet();
        totalBoxesDelivered.addAndGet(boxes);
    }

    public void recordStocked(int count) {
        totalBoxesStocked.addAndGet(count);
    }

    public void recordStockerWork(String stockerId, long ticks) {
        stockerWorkTicks
            .computeIfAbsent(stockerId, k -> new AtomicLong(0))
            .addAndGet(ticks);
    }

    // -----------------------------------------------------------------------------------------------------------------------------

    public void printSummary(long runTicks) {
        long picks    = totalPicks.get();
        double avgWait = picks > 0 ? (double) totalPickWaitTicks.get() / picks : 0.0;

        System.out.println();
        System.out.println("=== SIMULATION SUMMARY ===");
        System.out.printf("strategy              : %s%n", strategy);
        System.out.printf("run_ticks             : %d%n", runTicks);
        System.out.printf("deliveries            : %d%n", totalDeliveries.get());
        System.out.printf("boxes_delivered       : %d%n", totalBoxesDelivered.get());
        System.out.printf("boxes_stocked         : %d%n", totalBoxesStocked.get());
        System.out.printf("picks_completed       : %d%n", picks);
        System.out.printf("picks_per_1000_ticks  : %.2f%n",
                          runTicks > 0 ? picks * 1000.0 / runTicks : 0.0);
        System.out.printf("avg_pick_wait_ticks   : %.2f%n", avgWait);
        System.out.printf("max_pick_wait_ticks   : %d%n",  maxPickWaitTicks.get());
        System.out.println("stocker_work_ticks    :");
        for (var e : stockerWorkTicks.entrySet()) {
            System.out.printf("  %-6s : %d%n", e.getKey(), e.getValue().get());
        }
        System.out.println("==========================");
    }


    public void appendToCsv(long runTicks) {
        boolean fileExists = new java.io.File("stats.csv").exists();
        try (PrintWriter pw = new PrintWriter(new FileWriter("stats.csv", true))) {
            if (!fileExists) {
                pw.println("strategy,num_stockers,num_pickers,section_capacity,"
                         + "run_ticks,picks,picks_per_1000t,avg_wait,max_wait,"
                         + "boxes_stocked,deliveries");
            }
            long picks = totalPicks.get();
            pw.printf("%s,%d,%d,%d,%d,%d,%.2f,%.2f,%d,%d,%d%n",
                strategy, numStockers, numPickers, sectionCapacity, runTicks,
                picks,
                runTicks > 0 ? picks * 1000.0 / runTicks : 0.0,
                picks > 0 ? (double) totalPickWaitTicks.get() / picks : 0.0,
                maxPickWaitTicks.get(),
                totalBoxesStocked.get(),
                totalDeliveries.get());
        } catch (IOException e) {
            System.err.println("Warning: could not write stats.csv: " + e.getMessage());
        }
    }
}

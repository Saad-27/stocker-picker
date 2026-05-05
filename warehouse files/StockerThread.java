import java.util.List;
import java.util.Map;
import java.util.Random;

public class StockerThread extends Thread {

    private static final int TRAVEL_BASE   = 10;
    private static final int TRAVEL_PER_BOX = 1;
    private static final int MAX_RETRY_PASSES = 20;
    private static final int RETRY_WAIT_TICKS = 5;

    private final TickClock   clock;
    private final StagingArea staging;
    private final Map<SectionType, WarehouseSection> sections;
    private final TrolleyPool     trolleyPool;
    private final StockerStrategy strategy;
    private final EventLogger     logger;
    private final StatsCollector  stats;
    private final Random          random;

    private final int breakIntervalMin;
    private final int breakIntervalMax;
    private final int breakDuration;

    private long ticksUntilBreak;
    private long lastBreakCheckTick;

    private volatile boolean running = true;

    public StockerThread(String name, TickClock clock, StagingArea staging,
                         Map<SectionType, WarehouseSection> sections,
                         TrolleyPool trolleyPool, StockerStrategy strategy,
                         EventLogger logger, StatsCollector stats,
                         long seed, int breakIntervalMin, int breakIntervalMax,
                         int breakDuration) {
        super(name);
        setDaemon(true);
        this.clock            = clock;
        this.staging          = staging;
        this.sections         = sections;
        this.trolleyPool      = trolleyPool;
        this.strategy         = strategy;
        this.logger           = logger;
        this.stats            = stats;
        this.random           = new Random(seed);
        this.breakIntervalMin = breakIntervalMin;
        this.breakIntervalMax = breakIntervalMax;
        this.breakDuration    = breakDuration;
        // Stagger first break so all stockers dont pause at the same time
        this.ticksUntilBreak  = breakIntervalMin
            + random.nextInt(Math.max(1, breakIntervalMax - breakIntervalMin));
    }

    public void shutdown() { running = false; interrupt(); }

    @Override
    public void run() {
        lastBreakCheckTick = clock.getTick();

        while (running) {
            try {
                checkForBreak();

                // Acquire trolley
                long acquireStart = clock.getTick();
                Trolley trolley   = trolleyPool.acquire();
                logger.log(getName(),
                    "event=acquire_trolley trolley_id=" + trolley.id
                    + " waited_ticks=" + (clock.getTick() - acquireStart));

                // try/finally guarantees the trolley is always released
                boolean trolleyReleased = false;
                try {

                    java.util.List<SectionType> demandOrder = new java.util.ArrayList<>();
                    for (SectionType s : SectionType.values()) demandOrder.add(s);
                    demandOrder.sort((a, b) -> {
                        int emptyA = sections.get(a).getCount() == 0 ? 0 : 1;
                        int emptyB = sections.get(b).getCount() == 0 ? 0 : 1;
                        if (emptyA != emptyB) return emptyA - emptyB;
                        return sections.get(b).getWaitingPickerCount()
                             - sections.get(a).getWaitingPickerCount();
                    });

                    // Load boxes from staging (1 tick)
                    Map<SectionType, Integer> taken = staging.takeBoxes(10, demandOrder);
                    clock.sleep(1);
                    for (Map.Entry<SectionType, Integer> e : taken.entrySet()) {
                        trolley.addBoxes(e.getKey(), e.getValue());
                    }

                    StringBuilder loadSb = new StringBuilder("event=stocker_load");
                    for (SectionType s : SectionType.values()) {
                        loadSb.append(" ").append(s.name().toLowerCase())
                              .append("=").append(trolley.getBoxes(s));
                    }
                    loadSb.append(" total_load=").append(trolley.getTotalLoad())
                          .append(" trolley_id=").append(trolley.id);
                    logger.log(getName(), loadSb.toString());

                    // Multi-pass stocking loop
                    String currentLocation = "staging";
                    long workStart = clock.getTick();
                    int retryPasses = 0;

                    while (!trolley.isEmpty() && running && retryPasses < MAX_RETRY_PASSES) {
                        // Re-evaluate order
                        List<SectionType> order =
                            strategy.orderSections(trolley.getBoxMap(), sections);

                        boolean anyProgress = false;

                        for (SectionType sectionType : order) {
                            if (!running) break;
                            int toStock = trolley.getBoxes(sectionType);
                            if (toStock == 0) continue;

                            WarehouseSection section = sections.get(sectionType);

                            long travelTicks = TRAVEL_BASE
                                + (long) trolley.getTotalLoad() * TRAVEL_PER_BOX;
                            logger.log(getName(),
                                "event=move from=" + currentLocation
                                + " to=" + sectionType.name().toLowerCase()
                                + " load=" + trolley.getTotalLoad()
                                + " trolley_id=" + trolley.id);
                            clock.sleep(travelTicks);
                            currentLocation = sectionType.name().toLowerCase();

                            // Exclusive access 
                            section.acquireForStocking();

                            logger.log(getName(),
                                "event=stock_begin section=" + sectionType.name().toLowerCase()
                                + " amount=" + toStock
                                + " trolley_id=" + trolley.id);

                            int stocked = 0;
                            for (int i = 0; i < toStock && running; i++) {
                                if (!section.tryStockOne()) break;
                                clock.sleep(1);
                                stocked++;
                                stats.recordStocked(1);
                            }

                            section.releaseStocking();
                            trolley.removeBoxes(sectionType, stocked);

                            logger.log(getName(),
                                "event=stock_end section=" + sectionType.name().toLowerCase()
                                + " stocked=" + stocked
                                + " remaining_load=" + trolley.getTotalLoad()
                                + " trolley_id=" + trolley.id);

                            if (stocked > 0) anyProgress = true;
                        }

                        if (!trolley.isEmpty()) {
                            if (!anyProgress) {
                                retryPasses++;
                                logger.log(getName(),
                                    "event=waiting_for_space remaining_load="
                                    + trolley.getTotalLoad()
                                    + " retry_pass=" + retryPasses
                                    + " trolley_id=" + trolley.id);
                                clock.sleep(RETRY_WAIT_TICKS);
                            } else {
                                retryPasses = 0;
                            }
                        }
                    }

                    stats.recordStockerWork(getName(), clock.getTick() - workStart);

                    // Return to staging
                    long returnTravel = TRAVEL_BASE
                        + (long) trolley.getTotalLoad() * TRAVEL_PER_BOX;
                    logger.log(getName(),
                        "event=move from=" + currentLocation
                        + " to=staging load=" + trolley.getTotalLoad()
                        + " trolley_id=" + trolley.id);
                    clock.sleep(returnTravel);

                    if (!trolley.isEmpty()) {
                        staging.addDelivery(trolley.getBoxMap());
                        logger.log(getName(),
                            "event=leftover_returned count=" + trolley.getTotalLoad()
                            + " trolley_id=" + trolley.id);
                        trolley.clear();
                    }

                    logger.log(getName(),
                        "event=release_trolley trolley_id=" + trolley.id
                        + " remaining_load=0");
                    trolleyPool.release(trolley);
                    trolleyReleased = true;

                } finally {
                    // Only runs if the thread was interrupted before the normal release above
                    if (!trolleyReleased) {
                        if (!trolley.isEmpty()) {
                            staging.addDelivery(trolley.getBoxMap());
                            logger.log(getName(),
                                "event=emergency_return count=" + trolley.getTotalLoad()
                                + " trolley_id=" + trolley.id);
                            trolley.clear();
                        }
                        logger.log(getName(),
                            "event=release_trolley trolley_id=" + trolley.id
                            + " remaining_load=0");
                        trolleyPool.release(trolley);
                    }
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void checkForBreak() throws InterruptedException {
        long now = clock.getTick();
        if (now - lastBreakCheckTick >= ticksUntilBreak) {
            logger.log(getName(), "event=stocker_break_start duration=" + breakDuration);
            clock.sleep(breakDuration);
            logger.log(getName(), "event=stocker_break_end");
            lastBreakCheckTick = clock.getTick();
            ticksUntilBreak = breakIntervalMin
                + random.nextInt(Math.max(1, breakIntervalMax - breakIntervalMin));
        }
    }
}
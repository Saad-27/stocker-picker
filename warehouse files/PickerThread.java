import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

public class PickerThread extends Thread {

    private static final AtomicLong PICK_COUNTER = new AtomicLong(1);

    private final TickClock clock;
    private final Map<SectionType, WarehouseSection> sections;
    private final TrolleyPool    trolleyPool;
    private final EventLogger    logger;
    private final StatsCollector stats;
    private final Random         random;
    private final double         meanInterPickTicks;

    private volatile boolean running = true;

    public PickerThread(String name, TickClock clock,
                        Map<SectionType, WarehouseSection> sections,
                        TrolleyPool trolleyPool, EventLogger logger,
                        StatsCollector stats, long seed, int numPickers) {
        super(name);
        setDaemon(true);
        this.clock              = clock;
        this.sections           = sections;
        this.trolleyPool        = trolleyPool;
        this.logger             = logger;
        this.stats              = stats;
        this.random             = new Random(seed);
        this.meanInterPickTicks = 10.0 * numPickers;
    }

    public void shutdown() { running = false; interrupt(); }

    @Override
    public void run() {
        SectionType[] types = SectionType.values();

        while (running) {
            try {
                clock.sleep((long)(2.0 * random.nextDouble() * meanInterPickTicks));
                if (!running) break;

                long acquireStart = clock.getTick();
                Trolley trolley   = trolleyPool.acquire();
                logger.log(getName(),
                    "event=acquire_trolley trolley_id=" + trolley.id
                    + " waited_ticks=" + (clock.getTick() - acquireStart));

                // Section is chosen once and never changed for this attempt
                SectionType chosen = types[random.nextInt(types.length)];
                long pickId        = PICK_COUNTER.getAndIncrement();
                long pickStartTick = clock.getTick();
                boolean pickStartLogged = false;
                long waitedTicks   = -1;

                try {
                    logger.log(getName(),
                        "event=pick_start pick_id=" + pickId
                        + " section=" + chosen.name().toLowerCase()
                        + " trolley_id=" + trolley.id);
                    pickStartLogged = true;

                    waitedTicks = sections.get(chosen).waitAndPickOne(clock, pickStartTick);
                    clock.sleep(1);
                    stats.recordPick(waitedTicks);

                } finally {
                    // Guarantees pick_done is always logged after pick_start
                    // trolley is always released even on interruption
                    if (pickStartLogged) {
                        logger.log(getName(),
                            "event=pick_done pick_id=" + pickId
                            + " section=" + chosen.name().toLowerCase()
                            + " waited_ticks=" + waitedTicks
                            + " trolley_id=" + trolley.id);
                    }
                    logger.log(getName(), "event=release_trolley trolley_id=" + trolley.id);
                    trolleyPool.release(trolley);
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }
}
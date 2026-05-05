import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

/**
 * Generates deliveries of 10 boxes and deposits them in the staging area.
 *
 */
public class DeliveryThread extends Thread {

    private static final int DELIVERY_SIZE = 10;

    private final TickClock    clock;
    private final StagingArea  staging;
    private final EventLogger  logger;
    private final StatsCollector stats;
    private final Random       random;
    private final long         avgInterval; // ticks

    private volatile boolean running = true;

    public DeliveryThread(TickClock clock, StagingArea staging,
                          EventLogger logger, StatsCollector stats,
                          long seed, long avgInterval) {
        super("DEL");
        setDaemon(true);
        this.clock       = clock;
        this.staging     = staging;
        this.logger      = logger;
        this.stats       = stats;
        this.random      = new Random(seed);
        this.avgInterval = avgInterval;
    }

    public void shutdown() {
        running = false;
        interrupt();
    }

    @Override
    public void run() {
        while (running) {
            try {
                long wait = (long)(2.0 * random.nextDouble() * avgInterval);
                clock.sleep(wait);
                if (!running) break;

                Map<SectionType, Integer> delivery = generateDelivery();
                staging.addDelivery(delivery);

                StringBuilder sb = new StringBuilder("event=delivery_arrived");
                for (SectionType s : SectionType.values()) {
                    sb.append(" ").append(s.name().toLowerCase())
                      .append("=").append(delivery.getOrDefault(s, 0));
                }
                sb.append(" staging_total=").append(staging.getTotalBoxes());
                logger.log("DEL", sb.toString());

                stats.recordDelivery(DELIVERY_SIZE);

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private Map<SectionType, Integer> generateDelivery() {
        SectionType[] types = SectionType.values();
        Map<SectionType, Integer> delivery = new EnumMap<>(SectionType.class);
        for (SectionType t : types) delivery.put(t, 0);
        for (int i = 0; i < DELIVERY_SIZE; i++) {
            SectionType chosen = types[random.nextInt(types.length)];
            delivery.merge(chosen, 1, Integer::sum);
        }
        return delivery;
    }
}

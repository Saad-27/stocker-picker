import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Warehouse {

    public static void main(String[] args) throws Exception {

        String configPath = args.length > 0 ? args[0] : "warehouse.properties";
        Config cfg;
        try {
            cfg = new Config(configPath);
            System.out.println("Loaded config from: " + configPath);
        } catch (IOException e) {
            System.err.println("Warning: could not load '" + configPath
                + "' (" + e.getMessage() + "). Using built-in defaults.");
            // Write a default properties file so future runs can edit it
            cfg = writeAndLoadDefaults();
        }

        final long   tickMs          = cfg.getLong("tick_ms",                  100);
        final int    numStockers     = cfg.getInt ("num_stockers",               3);
        final int    numPickers      = cfg.getInt ("num_pickers",                5);
        final int    sectionCapacity = cfg.getInt ("section_capacity",          10);
        final long   deliveryAvg     = cfg.getLong("delivery_avg_interval",    100);
        final long   runTicks        = cfg.getLong("run_duration_ticks",       2000);
        final long   seed            = cfg.getLong("seed",                      42);
        final int    initialBoxes    = cfg.getInt ("initial_boxes_per_section",  5);
        final String strategyName    = cfg.getString("strategy",           "greedy");
        final int    breakMin        = cfg.getInt ("stocker_break_interval_min", 200);
        final int    breakMax        = cfg.getInt ("stocker_break_interval_max", 300);
        final int    breakDur        = cfg.getInt ("stocker_break_duration",     150);

        final int specDefaultK = (numStockers + numPickers) / 2;
        final int numTrolleys  = cfg.getInt("num_trolleys", specDefaultK);

        TickClock     clock  = new TickClock(tickMs);
        EventLogger   logger = new EventLogger(clock);
        StatsCollector stats = new StatsCollector();
        stats.configure(strategyName, numStockers, numPickers, sectionCapacity);

        Map<SectionType, WarehouseSection> sections = new LinkedHashMap<>();
        for (SectionType t : SectionType.values()) {
            sections.put(t, new WarehouseSection(t, sectionCapacity, initialBoxes));
        }

        StagingArea  staging     = new StagingArea();
        TrolleyPool  trolleyPool = new TrolleyPool(numTrolleys);

        StockerStrategy strategy;
        switch (strategyName.toLowerCase()) {
            case "random":    strategy = new RandomStockerStrategy(seed);   break;
            case "lookahead": strategy = new LookaheadStockerStrategy();    break;
            default:           strategy = new GreedyStockerStrategy();        break;
        }

        logger.log("MAIN",
            "event=simulation_start"
            + " strategy="     + strategyName
            + " run_ticks="    + runTicks
            + " tick_ms="      + tickMs
            + " stockers="     + numStockers
            + " pickers="      + numPickers
            + " trolleys="     + numTrolleys
            + " capacity="     + sectionCapacity
            + " initial_boxes=" + initialBoxes);


        DeliveryThread delivery = new DeliveryThread(
            clock, staging, logger, stats, seed, deliveryAvg);
        delivery.start();

        List<StockerThread> stockers = new ArrayList<>();
        for (int i = 1; i <= numStockers; i++) {
            StockerThread s = new StockerThread(
                "S" + i, clock, staging, sections, trolleyPool,
                strategy, logger, stats,
                seed + i, breakMin, breakMax, breakDur);
            s.start();
            stockers.add(s);
        }

        List<PickerThread> pickers = new ArrayList<>();
        for (int i = 1; i <= numPickers; i++) {
            PickerThread p = new PickerThread(
                "P" + i, clock, sections, trolleyPool,
                logger, stats, seed + 100 + i, numPickers);
            p.start();
            pickers.add(p);
        }

        clock.sleep(runTicks);

        logger.log("MAIN", "event=simulation_end");

        delivery.shutdown();
        stockers.forEach(StockerThread::shutdown);
        pickers.forEach(PickerThread::shutdown);

        delivery.join(2000);
        for (StockerThread s : stockers) s.join(2000);
        for (PickerThread  p : pickers)  p.join(2000);

        // Let the logger drain
        Thread.sleep(500);
        logger.stop();
        logger.flush();

        stats.printSummary(runTicks);
        stats.appendToCsv(runTicks);
    }

    private static Config writeAndLoadDefaults() throws Exception {
        String defaults =
            "# Warehouse Simulation Configuration\n"
          + "tick_ms=100\n"
          + "num_stockers=3\n"
          + "num_pickers=5\n"
          + "section_capacity=10\n"
          + "delivery_avg_interval=100\n"
          + "run_duration_ticks=2000\n"
          + "seed=42\n"
          + "strategy=greedy\n"
          + "initial_boxes_per_section=5\n"
          + "stocker_break_interval_min=200\n"
          + "stocker_break_interval_max=300\n"
          + "stocker_break_duration=150\n";
        java.nio.file.Files.writeString(
            java.nio.file.Path.of("warehouse.properties"), defaults);
        System.out.println("Created default warehouse.properties");
        return new Config("warehouse.properties");
    }
}
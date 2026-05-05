import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;


public interface StockerStrategy {
    /**
     * @param boxesToStock  map of section -> how many boxes the stocker is carrying for it
     * @param sections      live section objects 
     * @return  ordered list of sections to visit, most urgent first
     */
    List<SectionType> orderSections(Map<SectionType, Integer> boxesToStock,
                                    Map<SectionType, WarehouseSection> sections);
}


/**
 * Greedy strategy: prioritise sections that are empty first, then by descending number of waiting pickers
 *
 * minimises overall picker wait time by ensuring boxes reach the most
 */
class GreedyStockerStrategy implements StockerStrategy {

    @Override
    public List<SectionType> orderSections(Map<SectionType, Integer> boxesToStock,
                                           Map<SectionType, WarehouseSection> sections) {
        List<SectionType> order = new ArrayList<>();
        for (Map.Entry<SectionType, Integer> e : boxesToStock.entrySet()) {
            if (e.getValue() > 0) order.add(e.getKey());
        }

        order.sort(Comparator.comparingInt((SectionType s) -> {
            WarehouseSection sec = sections.get(s);
            // empty sections score lowest
            int emptyScore = sec.getCount() == 0 ? 0 : 1;
            return emptyScore;
        }).thenComparingInt(s -> -sections.get(s).getWaitingPickerCount())); // desc waiting pickers

        return order;
    }
}


/**
 * Random strategy: shuffle the sections each time
 * Used as a baseline
 */
class RandomStockerStrategy implements StockerStrategy {

    private final Random random;

    public RandomStockerStrategy(long seed) {
        this.random = new Random(seed);
    }

    @Override
    public List<SectionType> orderSections(Map<SectionType, Integer> boxesToStock,
                                           Map<SectionType, WarehouseSection> sections) {
        List<SectionType> order = new ArrayList<>();
        for (Map.Entry<SectionType, Integer> e : boxesToStock.entrySet()) {
            if (e.getValue() > 0) order.add(e.getKey());
        }
        Collections.shuffle(order, random);
        return order;
    }
}


/**
 * Look-ahead scores each candidate section by combining immediate picker urgency 
 * with the future travel savings gained by visiting it early
 */
class LookaheadStockerStrategy implements StockerStrategy {
    //subjective values
    private static final double PICKER_WEIGHT  = 5.0;  // ticks saved per waiting picker
    private static final double EMPTY_BONUS    = 10.0; // urgency bonus for empty sections
    private static final double TRAVEL_WEIGHT  = 1.0;  // weight of future travel savings

    @Override
    public List<SectionType> orderSections(Map<SectionType, Integer> boxesToStock,
                                           Map<SectionType, WarehouseSection> sections) {

        // Build candidate list
        List<SectionType> candidates = new ArrayList<>();
        for (Map.Entry<SectionType, Integer> e : boxesToStock.entrySet()) {
            if (e.getValue() > 0) candidates.add(e.getKey());
        }

        int totalCandidates = candidates.size();

        List<SectionType> ordered = new ArrayList<>();
        List<SectionType> remaining = new ArrayList<>(candidates);

        while (!remaining.isEmpty()) {
            int sectionsAfter = remaining.size() - 1; // legs remaining after picking this one
            SectionType best  = null;
            double bestScore  = Double.NEGATIVE_INFINITY;

            for (SectionType s : remaining) {
                WarehouseSection sec = sections.get(s);
                int boxes   = boxesToStock.get(s);
                int waiting = sec.getWaitingPickerCount();
                boolean empty = sec.getCount() == 0;

                double urgency = (waiting * PICKER_WEIGHT
                               + (empty ? EMPTY_BONUS : 0.0))
                               * boxes;

                // Each box we deposit here saves 1 tick per remaining leg
                double travelSavings = boxes * sectionsAfter * TRAVEL_WEIGHT;

                double score = urgency + travelSavings;

                if (score > bestScore) {
                    bestScore = score;
                    best = s;
                }
            }

            ordered.add(best);
            remaining.remove(best);
        }

        return ordered;
    }
}
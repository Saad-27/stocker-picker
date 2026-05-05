import java.util.EnumMap;
import java.util.Map;

public class Trolley {
    public final int id;
    private final Map<SectionType, Integer> boxes = new EnumMap<>(SectionType.class);
    private int totalLoad = 0;

    public Trolley(int id) {
        this.id = id;
        for (SectionType s : SectionType.values()) boxes.put(s, 0);
    }

    public void addBoxes(SectionType type, int count) {
        boxes.merge(type, count, Integer::sum);
        totalLoad += count;
    }

    public int getBoxes(SectionType type) {
        return boxes.getOrDefault(type, 0);
    }

    public void removeBoxes(SectionType type, int count) {
        boxes.merge(type, -count, Integer::sum);
        totalLoad -= count;
    }

    public int getTotalLoad() { return totalLoad; }

    public boolean isEmpty() { return totalLoad == 0; }

    public Map<SectionType, Integer> getBoxMap() {
        Map<SectionType, Integer> copy = new EnumMap<>(SectionType.class);
        for (Map.Entry<SectionType, Integer> e : boxes.entrySet()) {
            if (e.getValue() > 0) copy.put(e.getKey(), e.getValue());
        }
        return copy;
    }

    // Reset to empty 
    public void clear() {
        for (SectionType s : SectionType.values()) boxes.put(s, 0);
        totalLoad = 0;
    }
}

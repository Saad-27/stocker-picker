import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * All parameters have sensible defaults so partial configs work fine
 */
public class Config {
    private final Properties props = new Properties();

    public Config(String path) throws IOException {
        try (FileInputStream fis = new FileInputStream(path)) {
            props.load(fis);
        }
    }

    public int getInt(String key, int def) {
        String v = props.getProperty(key);
        return v != null ? Integer.parseInt(v.trim()) : def;
    }

    public long getLong(String key, long def) {
        String v = props.getProperty(key);
        return v != null ? Long.parseLong(v.trim()) : def;
    }

    public String getString(String key, String def) {
        return props.getProperty(key, def).trim();
    }
}

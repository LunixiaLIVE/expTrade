package net.lunix.exptrade;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerDataStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<Map<String, PlayerEntry>>() {}.getType();

    private static Map<String, PlayerEntry> data = new HashMap<>();

    public static class PlayerEntry {
        public int threshold = 0;
    }

    private static Path dataPath() {
        return ExpTradeCommon.CONFIG_DIR.resolve("exptrade").resolve("playerdata.json");
    }

    /** Starts empty each load, so a world opened after another never sees the last one's data. */
    public static void load() {
        data = new HashMap<>();
        Path path = dataPath();
        if (!Files.exists(path)) return;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Map<String, PlayerEntry> loaded = GSON.fromJson(reader, MAP_TYPE);
            if (loaded != null) {
                loaded.values().removeIf(e -> e == null);
                loaded.values().forEach(e -> e.threshold = Math.max(0, e.threshold));
                data = loaded;
            }
        } catch (Exception e) {
            JsonFiles.keepBroken(path, e);
        }
    }

    public static void save() {
        try {
            JsonFiles.write(dataPath(), GSON.toJson(data, MAP_TYPE));
        } catch (IOException e) {
            ExpTradeCommon.LOGGER.warn("[expTrade] Could not save playerdata.json: {}", e.toString());
        }
    }

    public static int getThreshold(UUID uuid) {
        PlayerEntry entry = data.get(uuid.toString());
        return entry != null ? entry.threshold : 0;
    }

    public static void setThreshold(UUID uuid, int threshold) {
        data.computeIfAbsent(uuid.toString(), k -> new PlayerEntry()).threshold = Math.max(0, threshold);
        save();
    }
}

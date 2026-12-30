package net.lunix.exptrade;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ModConfig {

    public static final int MIN_TIMEOUT = 10, MAX_TIMEOUT = 300;
    /** Most trades one player can have waiting for them. */
    public static final int MAX_INCOMING = 25;
    /** Most trades one player can have sent and still waiting. */
    public static final int MAX_OUTGOING = 5;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public int timeoutSeconds = 60;
    public int maxQueueSize   = MAX_INCOMING;
    public int maxOutgoing    = MAX_OUTGOING;

    private static ModConfig instance = new ModConfig();

    public static ModConfig get() {
        return instance;
    }

    private static Path configPath() {
        return ExpTradeCommon.CONFIG_DIR.resolve("exptrade.json");
    }

    /** Hand-edited values are pulled back into range instead of breaking trades. */
    private void clamp() {
        timeoutSeconds = Math.clamp(timeoutSeconds, MIN_TIMEOUT, MAX_TIMEOUT);
        maxQueueSize   = Math.clamp(maxQueueSize, 1, MAX_INCOMING);
        maxOutgoing    = Math.clamp(maxOutgoing, 1, MAX_OUTGOING);
    }

    /**
     * Loads the config and writes it back with any missing or out-of-range values fixed.
     * Returns false if the file existed but couldn't be read; it is then kept as a .bad
     * file and the current settings stay as they were.
     */
    public static boolean load() {
        Path path = configPath();
        boolean ok = true;
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                ModConfig loaded = GSON.fromJson(reader, ModConfig.class);
                if (loaded != null) instance = loaded;
            } catch (Exception e) {
                JsonFiles.keepBroken(path, e);
                ok = false;
            }
        }
        instance.clamp();
        save();
        return ok;
    }

    public static void save() {
        try {
            JsonFiles.write(configPath(), GSON.toJson(instance));
        } catch (IOException e) {
            ExpTradeCommon.LOGGER.warn("[expTrade] Could not save exptrade.json: {}", e.toString());
        }
    }
}

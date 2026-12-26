package dev.noiverre.cinder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CinderConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("hearts_of_cinder.json");
    private static Settings settings = new Settings();

    private CinderConfig() {}

    public static void load(Logger logger) {
        if (Files.exists(PATH)) {
            try {
                Settings loaded = GSON.fromJson(Files.readString(PATH), Settings.class);
                if (loaded != null) settings = loaded;
            } catch (IOException | RuntimeException exception) {
                logger.error("Could not read Hearts of Cinder config; using defaults", exception);
                settings = new Settings();
            }
        }
        validate(logger);
        try {
            Files.createDirectories(PATH.getParent());
            Files.writeString(PATH, GSON.toJson(settings));
        } catch (IOException exception) {
            logger.error("Could not write Hearts of Cinder config", exception);
        }
    }

    private static void validate(Logger logger) {
        if (settings.maxHearts < 1 || settings.maxHearts > 20) {
            logger.warn("maxHearts must be between 1 and 20; using 20");
            settings.maxHearts = 20;
        }
        if (settings.temporaryHeartRegenerationTimePercent <= -100.0) {
            logger.warn("temporaryHeartRegenerationTimePercent must be greater than -100; using 75");
            settings.temporaryHeartRegenerationTimePercent = 75.0;
        }
        if (settings.successfulSleepsToStabilize < 1) {
            logger.warn("successfulSleepsToStabilize must be at least 1; using 4");
            settings.successfulSleepsToStabilize = 4;
        }
    }

    public static int maxHearts() {
        return settings.maxHearts;
    }

    public static double temporaryHeartRegenerationTimePercent() {
        return settings.temporaryHeartRegenerationTimePercent;
    }

    public static int successfulSleepsToStabilize() {
        return settings.successfulSleepsToStabilize;
    }

    public static boolean showDebugHud() {
        return settings.showDebugHud;
    }

    private static final class Settings {
        int maxHearts = 20;
        double temporaryHeartRegenerationTimePercent = 75.0;
        int successfulSleepsToStabilize = 4;
        boolean showDebugHud = false;
    }
}

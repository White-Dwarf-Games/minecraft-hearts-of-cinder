package dev.noiverre.cinder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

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
        if (!Double.isFinite(settings.temporaryHeartRegenerationTimePercent)
                || settings.temporaryHeartRegenerationTimePercent <= -100.0) {
            logger.warn("temporaryHeartRegenerationTimePercent must be greater than -100; using 75");
            settings.temporaryHeartRegenerationTimePercent = 75.0;
        }
        if (settings.successfulSleepsToStabilize < 1) {
            logger.warn("successfulSleepsToStabilize must be at least 1; using 4");
            settings.successfulSleepsToStabilize = 4;
        }
        if (!isValidRecipe(settings.faintHeartRecipePattern, settings.faintHeartRecipeKey)) {
            logger.warn("Invalid faintHeartRecipePattern/faintHeartRecipeKey; using the default netherite/diamond/emerald recipe");
            settings.faintHeartRecipePattern = new String[] { "NNN", "DDD", "EEE" };
            settings.faintHeartRecipeKey = Map.of(
                    "N", "minecraft:netherite_ingot",
                    "D", "minecraft:diamond",
                    "E", "minecraft:emerald");
        }
    }

    private static boolean isValidRecipe(String[] pattern, Map<String, String> key) {
        if (pattern == null || pattern.length < 1 || pattern.length > 3 || key == null) return false;
        int width = pattern[0] == null ? 0 : pattern[0].length();
        if (width < 1 || width > 3) return false;
        boolean hasIngredient = false;
        for (String row : pattern) {
            if (row == null || row.length() != width) return false;
            for (int i = 0; i < row.length(); i++) {
                char symbol = row.charAt(i);
                if (symbol == ' ') continue;
                hasIngredient = true;
                String itemId = key.get(String.valueOf(symbol));
                Identifier identifier = itemId == null ? null : Identifier.tryParse(itemId);
                if (identifier == null || Registries.ITEM.getOrEmpty(identifier).isEmpty()
                        || Registries.ITEM.getOrEmpty(identifier).get() == Items.AIR) return false;
            }
        }
        if (!hasIngredient) return false;
        for (String symbol : key.keySet()) {
            if (symbol == null || symbol.length() != 1 || symbol.charAt(0) == ' '
                    || !containsSymbol(pattern, symbol.charAt(0))) return false;
        }
        return true;
    }

    private static boolean containsSymbol(String[] pattern, char symbol) {
        for (String row : pattern) if (row.indexOf(symbol) >= 0) return true;
        return false;
    }

    public static String[] faintHeartRecipePattern() {
        return settings.faintHeartRecipePattern.clone();
    }

    public static Map<String, String> faintHeartRecipeKey() {
        return new HashMap<>(settings.faintHeartRecipeKey);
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
        String[] faintHeartRecipePattern = { "NNN", "DDD", "EEE" };
        Map<String, String> faintHeartRecipeKey = new HashMap<>(Map.of(
                "N", "minecraft:netherite_ingot",
                "D", "minecraft:diamond",
                "E", "minecraft:emerald"));
    }
}

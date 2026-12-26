package com.example.softsnow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public class Config {
    public enum Prints { OFF, ME, PLAYERS, ALL }
    public enum Weather { OFF, SNOWFALL, BLIZZARD }

    public volatile boolean enabled = true;
    public volatile int height = 2;          // 1..8 пикселей
    public volatile int radius = 32;         // 16..64 блока
    public volatile int printSeconds = 60;   // сколько держится след
    public volatile boolean drifts = false;
    public volatile boolean coldOnly = false;
    public volatile boolean underGrass = true;
    public volatile Prints tracks = Prints.PLAYERS;
    public volatile Weather wind = Weather.BLIZZARD;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("softsnow.json");
    private static Config instance = new Config();

    public static Config get() { return instance; }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                Config c = GSON.fromJson(Files.readString(FILE), Config.class);
                if (c != null) instance = c;
            }
        } catch (Exception e) {
            System.err.println("[softsnow] config load failed: " + e);
        }
        Config c = instance;
        c.height = Math.max(1, Math.min(8, c.height));
        c.radius = Math.max(16, Math.min(64, c.radius));
        c.printSeconds = Math.max(10, Math.min(600, c.printSeconds));
        if (c.tracks == null) c.tracks = Prints.PLAYERS;
        if (c.wind == null) c.wind = Weather.BLIZZARD;
        save();
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(instance));
        } catch (Exception e) {
            System.err.println("[softsnow] config save failed: " + e);
        }
    }
}

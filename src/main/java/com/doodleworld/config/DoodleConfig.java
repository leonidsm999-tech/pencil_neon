package com.doodleworld.config;

import com.doodleworld.DoodleWorldMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class DoodleConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("doodlemod.json");

    public String geminiApiKey = "";
    public String model = "gemini-2.5-flash-lite";
    public boolean disableVanillaCrafting = true;
    public int raidIntervalMinutes = 17;

    private static DoodleConfig instance = new DoodleConfig();

    public static DoodleConfig get() {
        return instance;
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                instance = GSON.fromJson(Files.readString(CONFIG_PATH), DoodleConfig.class);
                if (instance == null) instance = new DoodleConfig();
            } catch (Exception e) {
                DoodleWorldMod.LOGGER.error("Failed to read doodlemod.json", e);
                instance = new DoodleConfig();
            }
        } else {
            save();
        }
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(instance));
        } catch (IOException e) {
            DoodleWorldMod.LOGGER.error("Failed to save doodlemod.json", e);
        }
    }
}

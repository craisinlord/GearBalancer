package com.craisinlord.gearbalancer.client;

import com.craisinlord.gearbalancer.Common;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClientSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ClientSettings current;

    public boolean pause_menu_button = true;

    public static ClientSettings get() {
        if (current == null) current = load();
        return current;
    }

    private static ClientSettings load() {
        Path file = Common.config().resolve("client.json");
        if (!Files.exists(file)) {
            ClientSettings fresh = new ClientSettings();
            Common.write(file, GSON.toJson(fresh));
            return fresh;
        }
        try {
            ClientSettings settings = GSON.fromJson(Common.read(file), ClientSettings.class);
            if (settings != null) return settings;
        } catch (RuntimeException broken) {
            Common.LOGGER.warn("config/gear_balancer/client.json is not valid. Using the defaults", broken);
        }
        return new ClientSettings();
    }
}

package com.craisinlord.gearbalancer.sync;

import com.craisinlord.gearbalancer.Common;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ServerSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public boolean editing = true;
    public boolean allow_remote_editing = true;
    public String viewer = "everyone";
    public boolean allow_world_changes;

    public static ServerSettings load() {
        Path file = Common.config().resolve("server.json");
        if (!Files.exists(file)) {
            ServerSettings fresh = new ServerSettings();
            Common.write(file, GSON.toJson(fresh));
            return fresh;
        }
        ServerSettings settings;
        try {
            settings = GSON.fromJson(Common.read(file), ServerSettings.class);
        } catch (JsonParseException broken) {
            Common.LOGGER.error("config/gear_balancer/server.json is not valid. Editing is off until it is fixed", broken);
            ServerSettings safe = new ServerSettings();
            safe.editing = false;
            return safe;
        }
        if (settings == null) return new ServerSettings();
        if (settings.viewer == null) settings.viewer = "everyone";
        return settings;
    }
}

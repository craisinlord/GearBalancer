package com.craisinlord.gearbalancer;

import com.craisinlord.gearbalancer.core.Snapshot;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import org.slf4j.Logger;

public final class Common {
    public static final String ID = "gear_balancer";
    public static final Logger LOGGER = LogUtils.getLogger();

    static Platform platform;
    private static String fingerprint;

    private Common() {
    }

    public static Path data() {
        return Platform.get().gameFolder().resolve(ID);
    }

    public static Path config() {
        return Platform.get().configFolder().resolve(ID);
    }

    public static synchronized String fingerprint() {
        if (fingerprint == null) {
            Map<String, String> mods = new TreeMap<>(Platform.get().mods());
            mods.remove(ID);
            fingerprint = Snapshot.fingerprint(mods);
        }
        return fingerprint;
    }

    public static boolean permits(PermissionSet permissions, int level) {
        return permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.byId(level)));
    }

    public static String read(Path file) {
        try {
            return Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        } catch (IOException broken) {
            LOGGER.error("Could not read {}", file, broken);
            return "";
        }
    }

    public static boolean write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException broken) {
            LOGGER.error("Could not write {}", file, broken);
            return false;
        }
    }
}

package com.craisinlord.gearbalancer;

import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.permissions.PermissionSet;

public final class Perms {
    private Perms() {
    }

    public static boolean has(PermissionSet set, int level) {
        return switch (level) {
            case 0 -> true;
            case 1 -> set.hasPermission(Permissions.COMMANDS_MODERATOR);
            case 2 -> set.hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case 3 -> set.hasPermission(Permissions.COMMANDS_ADMIN);
            default -> set.hasPermission(Permissions.COMMANDS_OWNER);
        };
    }
}

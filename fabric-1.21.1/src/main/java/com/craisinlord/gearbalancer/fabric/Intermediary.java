package com.craisinlord.gearbalancer.fabric;

import java.util.Map;

final class Intermediary {
    // prod fabric has intermediary names, map back to mojmap for the hook scan
    static final Map<String, String> METHODS = Map.ofEntries(
            Map.entry("method_7840", "releaseUsing"),
            Map.entry("method_19268", "getAllSupportedProjectiles"),
            Map.entry("method_24792", "getDefaultProjectileRange"),
            Map.entry("method_7870", "isEnchantable"),
            Map.entry("method_7837", "getEnchantmentValue"),
            Map.entry("method_7878", "isValidRepairItem"),
            Map.entry("method_7851", "appendHoverText"),
            Map.entry("method_7886", "isFoil"),
            Map.entry("method_31567", "isBarVisible"),
            Map.entry("method_31569", "getBarWidth"),
            Map.entry("method_31571", "getBarColor"),
            Map.entry("method_7864", "getName"),
            Map.entry("method_7866", "getDescriptionId"),
            Map.entry("method_7876", "getDescriptionId"));

    private Intermediary() {
    }
}

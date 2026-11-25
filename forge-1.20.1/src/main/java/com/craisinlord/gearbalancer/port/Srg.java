package com.craisinlord.gearbalancer.port;

import java.util.HashSet;
import java.util.Set;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import cpw.mods.modlauncher.api.INameMappingService;

public final class Srg {
    private Srg() {
    }

    // srg in prod, mojmap in dev. remapName works for both
    public static String method(String srg) {
        return ObfuscationReflectionHelper.remapName(INameMappingService.Domain.METHOD, srg);
    }

    public static Set<String> methods(Set<String> plain, String... srg) {
        Set<String> out = new HashSet<>(plain);
        for (String each : srg) out.add(method(each));
        return Set.copyOf(out);
    }
}

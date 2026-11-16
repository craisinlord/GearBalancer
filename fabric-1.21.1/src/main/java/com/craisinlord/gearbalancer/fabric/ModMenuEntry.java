package com.craisinlord.gearbalancer.fabric;

import com.craisinlord.gearbalancer.client.MenuButton;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public final class ModMenuEntry implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return MenuButton::config;
    }
}

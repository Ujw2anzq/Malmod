package de.malmod;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

public class MalMod implements ClientModInitializer {
    private boolean started;

    @Override
    public void onInitializeClient() {
        KeyMapping key = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.malmod.paint", InputConstants.KEY_M, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // Beim ersten Hauptmenü (oder in der Welt) die grauen Texturen erzeugen
            if (!started && (mc.gui.screen() instanceof TitleScreen || mc.level != null)) {
                started = true;
                GrayPack.setup(mc);
            }
            while (key.consumeClick()) {
                if (GrayPack.ready) mc.gui.setScreen(new PaintScreen());
            }
        });
    }
}

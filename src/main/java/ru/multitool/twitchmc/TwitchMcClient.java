package ru.multitool.twitchmc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TwitchMcClient implements ClientModInitializer {

    public static final String MOD_ID = "twitchmc";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        ModConfig.get();
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "twitch_chat"), new ChatHud());
        ClientTickEvents.END_CLIENT_TICK.register(client -> TwitchChat.tick());
        LOGGER.info("Twitch Minecraft: клиент запущен");
    }
}

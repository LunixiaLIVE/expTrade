package net.lunix.exptrade.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.lunix.exptrade.ExpTradeCommon;
import net.minecraft.server.level.ServerPlayer;

public class ExpTradeFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        ExpTradeCommon.init(FabricLoader.getInstance().getConfigDir());

        ServerLifecycleEvents.SERVER_STARTED.register(ExpTradeCommon::onServerStarted);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                ExpTradeCommon.registerCommands(dispatcher));
        ServerTickEvents.END_SERVER_TICK.register(ExpTradeCommon::onServerTick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ExpTradeCommon.onServerStopped());
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) ExpTradeCommon.onPlayerDeath(player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ExpTradeCommon.onPlayerQuit(handler.getPlayer()));

        // Old versions kept the threshold in player NBT. It is no longer read; this only
        // removes it from the player's save file when they join.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                handler.getPlayer().removeAttached(PlayerAttachments.THRESHOLD));
    }
}

package net.bandit.advancement_portals;

import com.mojang.logging.LogUtils;
import net.bandit.advancement_portals.config.Config;
import net.bandit.advancement_portals.gate.GateManager;
import net.bandit.advancement_portals.team.FTBTeamsCompat;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

@Mod(AdvPortalsMod.MODID)
public final class AdvPortalsMod {
    public static final String MODID = "advancement_portals";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AdvPortalsMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        GateManager.reloadAndValidate(event.getServer());

        if (Config.ENABLE_FTB_TEAM_ADVANCEMENT_SHARING.get()) {
            if (FTBTeamsCompat.isModLoaded()) {
                LOGGER.info("FTB Teams advancement sharing is enabled.");
            } else {
                LOGGER.info("FTB Teams advancement sharing is enabled in config, but FTB Teams is not installed. Continuing without it.");
            }
        }
    }
}

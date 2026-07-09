package net.bandit.advancement_portals.events;

import net.bandit.advancement_portals.AdvPortalsMod;
import net.bandit.advancement_portals.config.Config;
import net.bandit.advancement_portals.gate.GateDefinition;
import net.bandit.advancement_portals.gate.GateManager;
import net.bandit.advancement_portals.team.TeamAdvancementService;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Blocks dimension travel when the destination gate is incomplete. */
@EventBusSubscriber(modid = AdvPortalsMod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class DimensionTravelEventHandler {
    private static final Map<UUID, Integer> LAST_WARNING_TICK = new HashMap<>();

    private DimensionTravelEventHandler() {
    }

    @SubscribeEvent
    public static void onPlayerChangeDimension(EntityTravelToDimensionEvent event) {
        Entity entity = event.getEntity();
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        if (!Config.ENABLE_DIMENSION_GATING.get() || shouldBypass(player)) {
            return;
        }

        Identifier destinationId = event.getDimension().identifier();
        GateDefinition gate = GateManager.getGate(destinationId).orElse(null);
        if (gate == null) {
            return;
        }

        TeamAdvancementService.synchronizePortalRequirements(player, gate.advancementIds());

        GateManager.Evaluation evaluation = GateManager.evaluate(player, gate);
        if (evaluation.unlocked()) {
            return;
        }

        event.setCanceled(true);
        int retryDelayTicks = Config.BLOCKED_PORTAL_RETRY_DELAY_TICKS.get();
        if (retryDelayTicks > 0) {
            player.setPortalCooldown(retryDelayTicks);
        }

        if (canSendWarning(player)) {
            sendLockedMessage(player, gate, evaluation);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_WARNING_TICK.remove(event.getEntity().getUUID());
    }

    private static boolean shouldBypass(ServerPlayer player) {
        if (Config.BYPASS_CREATIVE_PLAYERS.get() && player.isCreative()) {
            return true;
        }
        if (Config.BYPASS_SPECTATOR_PLAYERS.get() && player.isSpectator()) {
            return true;
        }
        if (!Config.ALLOW_OPERATOR_BYPASS.get()) {
            return false;
        }

        Permission permission = switch (Config.OPERATOR_BYPASS_LEVEL.get()) {
            case 1 -> Permissions.COMMANDS_MODERATOR;
            case 2 -> Permissions.COMMANDS_GAMEMASTER;
            case 3 -> Permissions.COMMANDS_ADMIN;
            case 4 -> Permissions.COMMANDS_OWNER;
            default -> Permissions.COMMANDS_GAMEMASTER;
        };
        return player.permissions().hasPermission(permission);
    }

    private static boolean canSendWarning(ServerPlayer player) {
        int cooldownTicks = Config.WARNING_COOLDOWN_SECONDS.get() * 20;
        int currentTick = player.level().getServer().getTickCount();
        Integer lastTick = LAST_WARNING_TICK.get(player.getUUID());

        if (cooldownTicks > 0 && lastTick != null && currentTick - lastTick < cooldownTicks) {
            return false;
        }

        LAST_WARNING_TICK.put(player.getUUID(), currentTick);
        return true;
    }

    private static void sendLockedMessage(
            ServerPlayer player,
            GateDefinition gate,
            GateManager.Evaluation evaluation
    ) {
        String dimensionName = GateManager.formatDimensionName(gate.dimensionId());
        player.sendSystemMessage(
                Component.literal("Travel locked: ")
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                        .append(Component.literal(dimensionName).withStyle(ChatFormatting.GOLD))
        );

        String instruction = gate.matchMode() == GateDefinition.MatchMode.ALL
                ? "Complete all of the following advancements:"
                : "Complete any one of the following advancements:";
        player.sendSystemMessage(Component.literal(instruction).withStyle(ChatFormatting.GRAY));

        for (Identifier advancementId : evaluation.missingAdvancements()) {
            AdvancementHolder advancement = player.level().getServer().getAdvancements().get(advancementId);
            if (advancement == null) {
                player.sendSystemMessage(
                        Component.literal("  • Unknown advancement: ")
                                .withStyle(ChatFormatting.DARK_RED)
                                .append(Component.literal(advancementId.toString()).withStyle(ChatFormatting.RED))
                );
                continue;
            }

            DisplayInfo display = advancement.value().display().orElse(null);
            if (display == null) {
                player.sendSystemMessage(
                        Component.literal("  • ")
                                .withStyle(ChatFormatting.DARK_GRAY)
                                .append(Component.literal(advancementId.toString()).withStyle(ChatFormatting.YELLOW))
                );
                continue;
            }

            Component title = display.getTitle().copy().withStyle(display.getType().getChatColor());
            player.sendSystemMessage(Component.literal("  • ").withStyle(ChatFormatting.DARK_GRAY).append(title));

            if (Config.SHOW_ADVANCEMENT_DESCRIPTIONS.get()) {
                player.sendSystemMessage(
                        Component.literal("      ")
                                .append(display.getDescription().copy().withStyle(ChatFormatting.GRAY))
                );
            }
        }

        player.sendOverlayMessage(
                Component.literal(dimensionName + " is still locked.").withStyle(ChatFormatting.RED)
        );
    }
}

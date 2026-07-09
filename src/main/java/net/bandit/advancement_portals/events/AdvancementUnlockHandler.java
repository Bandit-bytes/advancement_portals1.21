package net.bandit.advancement_portals.events;

import net.bandit.advancement_portals.AdvPortalsMod;
import net.bandit.advancement_portals.config.Config;
import net.bandit.advancement_portals.gate.GateDefinition;
import net.bandit.advancement_portals.gate.GateManager;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/** Announces the exact moment an advancement completes a configured gate. */
@EventBusSubscriber(modid = AdvPortalsMod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class AdvancementUnlockHandler {
    private AdvancementUnlockHandler() {
    }

    @SubscribeEvent
    public static void onAdvancementUnlocked(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            handleCompletedAdvancement(player, event.getAdvancement());
        }
    }

    /**
     * NeoForge 1.21.1 only fires AdvancementEarnEvent for advancements with display data.
     * This catches hidden/display-less progression advancements without double-notifying visible ones.
     */
    @SubscribeEvent
    public static void onHiddenAdvancementCompleted(AdvancementEvent.AdvancementProgressEvent event) {
        if (event.getProgressType() != AdvancementEvent.AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()
                || event.getAdvancement().value().display().isPresent()
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        handleCompletedAdvancement(player, event.getAdvancement());
    }

    private static void handleCompletedAdvancement(ServerPlayer player, AdvancementHolder earned) {
        if (!Config.ENABLE_DIMENSION_GATING.get() || !Config.SHOW_DIMENSION_UNLOCK_MESSAGES.get()) {
            return;
        }

        ResourceLocation earnedId = earned.id();
        for (GateDefinition gate : GateManager.getGates()) {
            if (!gate.advancementIds().contains(earnedId)) {
                continue;
            }

            GateManager.Evaluation evaluation = GateManager.evaluate(player, gate);
            if (!evaluation.unlocked() || wasAlreadyUnlockedBeforeThisAdvancement(gate, evaluation, earnedId)) {
                continue;
            }

            String dimensionName = GateManager.formatDimensionName(gate.dimensionId());
            player.sendSystemMessage(
                    Component.literal("Dimension unlocked: ")
                            .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                            .append(Component.literal(dimensionName).withStyle(ChatFormatting.GOLD))
            );
            player.displayClientMessage(
                    Component.literal("You can now enter " + dimensionName + "!").withStyle(ChatFormatting.GREEN),
                    true
            );
        }
    }

    private static boolean wasAlreadyUnlockedBeforeThisAdvancement(
            GateDefinition gate,
            GateManager.Evaluation evaluation,
            ResourceLocation earnedId
    ) {
        if (gate.matchMode() == GateDefinition.MatchMode.ALL) {
            return false;
        }
        return evaluation.completedAdvancements().stream().anyMatch(id -> !id.equals(earnedId));
    }
}

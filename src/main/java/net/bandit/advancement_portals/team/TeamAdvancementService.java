package net.bandit.advancement_portals.team;

import com.mojang.logging.LogUtils;
import net.bandit.advancement_portals.AdvPortalsMod;
import net.bandit.advancement_portals.config.Config;
import net.bandit.advancement_portals.gate.GateManager;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Handles immediate and offline-safe advancement sharing for FTB Teams parties. */
@EventBusSubscriber(modid = AdvPortalsMod.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class TeamAdvancementService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> ACTIVE_GRANTS = ConcurrentHashMap.newKeySet();

    private TeamAdvancementService() {
    }

    @SubscribeEvent
    public static void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer source) {
            shareEarnedAdvancement(source, event.getAdvancement());
        }
    }

    /** See AdvancementUnlockHandler: display-less advancements need the progress event on NeoForge 26.1.2. */
    @SubscribeEvent
    public static void onHiddenAdvancementCompleted(AdvancementEvent.AdvancementProgressEvent event) {
        if (event.getProgressType() != AdvancementEvent.AdvancementProgressEvent.ProgressType.GRANT
                || !event.getAdvancementProgress().isDone()
                || event.getAdvancement().value().display().isPresent()
                || !(event.getEntity() instanceof ServerPlayer source)) {
            return;
        }
        shareEarnedAdvancement(source, event.getAdvancement());
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (Config.SYNC_TEAM_ADVANCEMENTS_ON_LOGIN.get()) {
            synchronizePlayer(player);
        }
    }

    public static void synchronizePlayer(ServerPlayer player) {
        if (!isEnabled()) {
            return;
        }

        Set<UUID> memberIds = FTBTeamsCompat.getTeamMemberIds(player);
        if (memberIds.size() <= 1) {
            return;
        }

        TeamAdvancementData data = TeamAdvancementData.get(player.level().getServer());
        Set<Identifier> portalRequirements = GateManager.getRequiredAdvancementIds();
        for (UUID memberId : memberIds) {
            ServerPlayer onlineMember = player.level().getServer().getPlayerList().getPlayer(memberId);
            if (onlineMember != null) {
                captureExistingProgress(onlineMember, portalRequirements, memberIds, data);
            }
        }

        data.mergeForPlayers(memberIds);
        Set<Identifier> sharedAdvancements = data.getMergedAdvancements(memberIds);
        for (Identifier advancementId : sharedAdvancements) {
            AdvancementHolder advancement = player.level().getServer().getAdvancements().get(advancementId);
            if (advancement != null && isShareable(advancementId)) {
                grantAdvancement(player, advancement, true);
            }
        }
    }

    /** Performs a small, gate-scoped synchronization before portal evaluation. */
    public static void synchronizePortalRequirements(
            ServerPlayer player,
            Iterable<Identifier> requiredAdvancements
    ) {
        if (!isEnabled()) {
            return;
        }

        Set<Identifier> requirements = new LinkedHashSet<>();
        for (Identifier advancementId : requiredAdvancements) {
            if (isShareable(advancementId)) {
                requirements.add(advancementId);
            }
        }
        if (requirements.isEmpty()) {
            return;
        }

        Set<UUID> memberIds = FTBTeamsCompat.getTeamMemberIds(player);
        if (memberIds.size() <= 1) {
            return;
        }

        TeamAdvancementData data = TeamAdvancementData.get(player.level().getServer());
        for (UUID memberId : memberIds) {
            ServerPlayer onlineMember = player.level().getServer().getPlayerList().getPlayer(memberId);
            if (onlineMember != null) {
                captureExistingProgress(onlineMember, requirements, memberIds, data);
            }
        }

        Set<Identifier> knownByTeam = data.getMergedAdvancements(memberIds);
        for (Identifier advancementId : requirements) {
            if (!knownByTeam.contains(advancementId)) {
                continue;
            }

            data.recordForPlayers(memberIds, advancementId);
            AdvancementHolder advancement = player.level().getServer().getAdvancements().get(advancementId);
            if (advancement != null) {
                grantAdvancement(player, advancement, true);
            }
        }
    }

    private static void shareEarnedAdvancement(ServerPlayer source, AdvancementHolder advancement) {
        if (!isEnabled()) {
            return;
        }

        Identifier advancementId = advancement.id();
        if (ACTIVE_GRANTS.contains(source.getUUID() + "::" + advancementId)
                || !isShareable(advancementId)) {
            return;
        }

        Set<UUID> memberIds = FTBTeamsCompat.getTeamMemberIds(source);
        if (memberIds.size() <= 1) {
            return;
        }

        TeamAdvancementData.get(source.level().getServer()).recordForPlayers(memberIds, advancementId);

        for (UUID memberId : memberIds) {
            if (memberId.equals(source.getUUID())) {
                continue;
            }
            ServerPlayer teammate = source.level().getServer().getPlayerList().getPlayer(memberId);
            if (teammate != null) {
                grantAdvancement(teammate, advancement, true);
            }
        }
    }

    private static void captureExistingProgress(
            ServerPlayer player,
            Iterable<Identifier> advancementIds,
            Set<UUID> memberIds,
            TeamAdvancementData data
    ) {
        for (Identifier advancementId : advancementIds) {
            AdvancementHolder advancement = player.level().getServer().getAdvancements().get(advancementId);
            if (advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone()) {
                data.recordForPlayers(memberIds, advancementId);
            }
        }
    }

    private static boolean grantAdvancement(ServerPlayer target, AdvancementHolder advancement, boolean notify) {
        AdvancementProgress progress = target.getAdvancements().getOrStartProgress(advancement);
        if (progress.isDone()) {
            return false;
        }

        String guardKey = target.getUUID() + "::" + advancement.id();
        if (!ACTIVE_GRANTS.add(guardKey)) {
            return false;
        }

        boolean grantedAny = false;
        try {
            List<String> remainingCriteria = new ArrayList<>();
            progress.getRemainingCriteria().forEach(remainingCriteria::add);
            for (String criterion : remainingCriteria) {
                grantedAny |= target.getAdvancements().award(advancement, criterion);
            }
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to share advancement {} with player {}", advancement.id(), target.getUUID(), exception);
        } finally {
            ACTIVE_GRANTS.remove(guardKey);
        }

        if (grantedAny && notify && Config.NOTIFY_TEAM_ADVANCEMENT_SHARES.get()) {
            Component title = advancement.value().display()
                    .map(display -> display.getTitle().copy())
                    .orElseGet(() -> Component.literal(advancement.id().toString()));
            target.sendSystemMessage(
                    Component.literal("Team advancement shared: ")
                            .withStyle(ChatFormatting.AQUA)
                            .append(title.copy().withStyle(ChatFormatting.YELLOW))
            );
        }

        return grantedAny;
    }

    private static boolean isShareable(Identifier advancementId) {
        boolean portalRequirement = GateManager.isPortalRequirement(advancementId);
        String path = advancementId.getPath();
        boolean recipeAdvancement = path.startsWith("recipes/") || path.contains("/recipes/");

        if (!portalRequirement && recipeAdvancement && !Config.SHARE_RECIPE_ADVANCEMENTS.get()) {
            return false;
        }

        return !Config.SHARE_ONLY_PORTAL_ADVANCEMENTS.get() || portalRequirement;
    }

    private static boolean isEnabled() {
        return Config.ENABLE_FTB_TEAM_ADVANCEMENT_SHARING.get() && FTBTeamsCompat.isModLoaded();
    }
}

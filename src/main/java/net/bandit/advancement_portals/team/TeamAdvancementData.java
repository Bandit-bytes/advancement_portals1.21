package net.bandit.advancement_portals.team;

import com.mojang.serialization.Codec;
import net.bandit.advancement_portals.AdvPortalsMod;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent advancement knowledge used to include teammates who are offline. */
public final class TeamAdvancementData extends SavedData {
    private static final Codec<TeamAdvancementData> CODEC = Codec
            .unboundedMap(Codec.STRING, Identifier.CODEC.listOf())
            .xmap(TeamAdvancementData::fromSerialized, TeamAdvancementData::toSerialized);

    private static final SavedDataType<TeamAdvancementData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AdvPortalsMod.MODID, "team_advancements"),
            TeamAdvancementData::new,
            CODEC
    );

    private final Map<UUID, Set<Identifier>> advancementsByPlayer = new HashMap<>();

    public static TeamAdvancementData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    private static TeamAdvancementData fromSerialized(Map<String, List<Identifier>> serialized) {
        TeamAdvancementData data = new TeamAdvancementData();
        for (Map.Entry<String, List<Identifier>> entry : serialized.entrySet()) {
            try {
                UUID playerId = UUID.fromString(entry.getKey());
                data.advancementsByPlayer.put(playerId, new LinkedHashSet<>(entry.getValue()));
            } catch (IllegalArgumentException ignored) {
                AdvPortalsMod.LOGGER.warn("Ignoring invalid player UUID '{}' in saved team advancement data.", entry.getKey());
            }
        }
        return data;
    }

    private Map<String, List<Identifier>> toSerialized() {
        Map<String, List<Identifier>> serialized = new LinkedHashMap<>();
        for (Map.Entry<UUID, Set<Identifier>> entry : advancementsByPlayer.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                serialized.put(entry.getKey().toString(), new ArrayList<>(entry.getValue()));
            }
        }
        return serialized;
    }

    public boolean recordForPlayers(Set<UUID> playerIds, Identifier advancementId) {
        boolean changed = false;
        for (UUID playerId : playerIds) {
            changed |= advancementsByPlayer
                    .computeIfAbsent(playerId, ignored -> new LinkedHashSet<>())
                    .add(advancementId);
        }
        if (changed) {
            setDirty();
        }
        return changed;
    }

    public boolean mergeForPlayers(Set<UUID> playerIds) {
        Set<Identifier> merged = getMergedAdvancements(playerIds);
        boolean changed = false;
        for (UUID playerId : playerIds) {
            changed |= advancementsByPlayer
                    .computeIfAbsent(playerId, ignored -> new LinkedHashSet<>())
                    .addAll(merged);
        }
        if (changed) {
            setDirty();
        }
        return changed;
    }

    public Set<Identifier> getMergedAdvancements(Set<UUID> playerIds) {
        Set<Identifier> merged = new LinkedHashSet<>();
        for (UUID playerId : playerIds) {
            Set<Identifier> advancements = advancementsByPlayer.get(playerId);
            if (advancements != null) {
                merged.addAll(advancements);
            }
        }
        return merged;
    }
}

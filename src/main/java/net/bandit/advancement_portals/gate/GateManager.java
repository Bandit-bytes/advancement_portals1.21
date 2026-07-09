package net.bandit.advancement_portals.gate;

import com.mojang.logging.LogUtils;
import net.bandit.advancement_portals.config.Config;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Parses, validates, and evaluates every configured dimension gate. */
public final class GateManager {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static Map<Identifier, GateDefinition> cachedGates = Map.of();
    private static Set<Identifier> cachedRequiredAdvancements = Set.of();
    private static List<String> cachedRawEntries = List.of();
    private static boolean cacheInitialized;

    private GateManager() {
    }

    public static Optional<GateDefinition> getGate(Identifier dimensionId) {
        ensureCurrent();
        return Optional.ofNullable(cachedGates.get(dimensionId));
    }

    public static List<GateDefinition> getGates() {
        ensureCurrent();
        return List.copyOf(cachedGates.values());
    }

    public static Set<Identifier> getRequiredAdvancementIds() {
        ensureCurrent();
        return cachedRequiredAdvancements;
    }

    public static boolean isPortalRequirement(Identifier advancementId) {
        return getRequiredAdvancementIds().contains(advancementId);
    }

    public static Evaluation evaluate(ServerPlayer player, GateDefinition gate) {
        List<Identifier> completed = new ArrayList<>();
        List<Identifier> missing = new ArrayList<>();
        List<Identifier> unknown = new ArrayList<>();

        for (Identifier advancementId : gate.advancementIds()) {
            AdvancementHolder advancement = player.level().getServer().getAdvancements().get(advancementId);
            if (advancement == null) {
                unknown.add(advancementId);
                missing.add(advancementId);
            } else if (player.getAdvancements().getOrStartProgress(advancement).isDone()) {
                completed.add(advancementId);
            } else {
                missing.add(advancementId);
            }
        }

        boolean unlocked = switch (gate.matchMode()) {
            case ALL -> missing.isEmpty();
            case ANY -> !completed.isEmpty();
        };

        return new Evaluation(unlocked, List.copyOf(completed), List.copyOf(missing), List.copyOf(unknown));
    }

    public static void reloadAndValidate(MinecraftServer server) {
        synchronized (GateManager.class) {
            cacheInitialized = false;
            ensureCurrent();
        }

        int issueCount = 0;
        for (GateDefinition gate : getGates()) {
            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, gate.dimensionId());
            if (server.getLevel(dimensionKey) == null) {
                LOGGER.warn("Dimension gate references a dimension that is not currently loaded: {}", gate.dimensionId());
                issueCount++;
            }

            for (Identifier advancementId : gate.advancementIds()) {
                if (server.getAdvancements().get(advancementId) == null) {
                    LOGGER.error(
                            "Dimension gate for {} references an unknown advancement: {}. " +
                                    "Players will remain blocked until the ID is corrected or the datapack/mod providing it is loaded.",
                            gate.dimensionId(), advancementId
                    );
                    issueCount++;
                }
            }
        }

        LOGGER.info(
                "Loaded {} dimension gate(s) containing {} unique advancement requirement(s). Validation found {} issue(s).",
                getGates().size(), getRequiredAdvancementIds().size(), issueCount
        );
    }

    public static String formatDimensionName(Identifier dimensionId) {
        String id = dimensionId.toString();
        return switch (id) {
            case "minecraft:overworld" -> "The Overworld";
            case "minecraft:the_nether" -> "The Nether";
            case "minecraft:the_end" -> "The End";
            default -> {
                String path = dimensionId.getPath().replace('/', ' ').replace('_', ' ').replace('-', ' ');
                StringBuilder result = new StringBuilder();
                for (String word : path.split("\\s+")) {
                    if (word.isBlank()) {
                        continue;
                    }
                    if (!result.isEmpty()) {
                        result.append(' ');
                    }
                    result.append(Character.toUpperCase(word.charAt(0)));
                    if (word.length() > 1) {
                        result.append(word.substring(1));
                    }
                }
                yield result.isEmpty() ? dimensionId.toString() : result.toString();
            }
        };
    }

    private static void ensureCurrent() {
        List<String> rawEntries = Config.DIMENSION_REQUIREMENTS.get().stream().map(String::valueOf).toList();
        if (cacheInitialized && rawEntries.equals(cachedRawEntries)) {
            return;
        }

        synchronized (GateManager.class) {
            rawEntries = Config.DIMENSION_REQUIREMENTS.get().stream().map(String::valueOf).toList();
            if (cacheInitialized && rawEntries.equals(cachedRawEntries)) {
                return;
            }

            Map<Identifier, GateDefinition> parsed = new LinkedHashMap<>();
            int entryNumber = 0;
            for (String rawEntry : rawEntries) {
                entryNumber++;
                parseEntry(rawEntry, entryNumber).ifPresent(gate -> {
                    GateDefinition previous = parsed.put(gate.dimensionId(), gate);
                    if (previous != null) {
                        LOGGER.warn(
                                "Multiple dimensionRequirements entries target {}. The final entry replaces the earlier one.",
                                gate.dimensionId()
                        );
                    }
                });
            }

            Set<Identifier> requiredAdvancements = new LinkedHashSet<>();
            for (GateDefinition gate : parsed.values()) {
                requiredAdvancements.addAll(gate.advancementIds());
            }

            cachedGates = Collections.unmodifiableMap(parsed);
            cachedRequiredAdvancements = Collections.unmodifiableSet(requiredAdvancements);
            cachedRawEntries = List.copyOf(rawEntries);
            cacheInitialized = true;
        }
    }

    static Optional<GateDefinition> parseEntry(String rawEntry, int entryNumber) {
        if (rawEntry == null || rawEntry.isBlank()) {
            return Optional.empty();
        }

        String dimensionText;
        String requirementsText;
        GateDefinition.MatchMode mode = GateDefinition.MatchMode.ALL;

        if (rawEntry.contains("|")) {
            String[] parts = rawEntry.split("\\|", 3);
            if (parts.length != 3) {
                LOGGER.error("Invalid dimensionRequirements entry #{}: '{}'. Expected: dimension | ALL/ANY | advancements", entryNumber, rawEntry);
                return Optional.empty();
            }
            dimensionText = parts[0].trim();
            try {
                mode = GateDefinition.MatchMode.valueOf(parts[1].trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                LOGGER.error("Invalid gate mode in entry #{}: '{}'. Use ALL or ANY.", entryNumber, parts[1].trim());
                return Optional.empty();
            }
            requirementsText = parts[2].trim();
        } else {
            String[] parts = rawEntry.split("=", 2);
            if (parts.length != 2) {
                LOGGER.error("Invalid legacy dimensionRequirements entry #{}: '{}'. Expected: dimension=[advancement,...]", entryNumber, rawEntry);
                return Optional.empty();
            }
            dimensionText = parts[0].trim();
            requirementsText = parts[1].trim();
        }

        Identifier dimensionId = parseId(dimensionText, "dimension", entryNumber);
        if (dimensionId == null) {
            return Optional.empty();
        }

        requirementsText = stripMatchingBrackets(requirementsText);
        List<Identifier> advancementIds = new ArrayList<>();
        Set<Identifier> seen = new LinkedHashSet<>();
        for (String requirement : requirementsText.split(",")) {
            String trimmed = requirement.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Identifier advancementId = parseId(trimmed, "advancement", entryNumber);
            if (advancementId != null && seen.add(advancementId)) {
                advancementIds.add(advancementId);
            }
        }

        if (advancementIds.isEmpty()) {
            LOGGER.error("Dimension gate entry #{} for {} contains no valid advancement IDs and will be ignored.", entryNumber, dimensionId);
            return Optional.empty();
        }

        return Optional.of(new GateDefinition(dimensionId, mode, List.copyOf(advancementIds)));
    }

    private static Identifier parseId(String value, String type, int entryNumber) {
        Identifier id = Identifier.tryParse(value);
        if (id == null) {
            LOGGER.error("Invalid {} ID '{}' in dimensionRequirements entry #{}.", type, value, entryNumber);
        }
        return id;
    }

    private static String stripMatchingBrackets(String text) {
        String result = text.trim();
        if (result.length() >= 2 && result.startsWith("[") && result.endsWith("]")) {
            return result.substring(1, result.length() - 1).trim();
        }
        return result;
    }

    public record Evaluation(
            boolean unlocked,
            List<Identifier> completedAdvancements,
            List<Identifier> missingAdvancements,
            List<Identifier> unknownAdvancements
    ) {
    }
}

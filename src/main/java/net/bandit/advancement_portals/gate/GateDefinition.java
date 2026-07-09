package net.bandit.advancement_portals.gate;

import net.minecraft.resources.Identifier;

import java.util.List;

public record GateDefinition(
        Identifier dimensionId,
        MatchMode matchMode,
        List<Identifier> advancementIds
) {
    public enum MatchMode {
        ALL,
        ANY
    }
}

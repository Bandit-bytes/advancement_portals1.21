package net.bandit.advancement_portals.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/** Common/server configuration kept in parity across supported Advancement Portals editions. */
public final class Config {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLE_DIMENSION_GATING;
    public static final ModConfigSpec.BooleanValue BYPASS_CREATIVE_PLAYERS;
    public static final ModConfigSpec.BooleanValue BYPASS_SPECTATOR_PLAYERS;
    public static final ModConfigSpec.BooleanValue ALLOW_OPERATOR_BYPASS;
    public static final ModConfigSpec.IntValue OPERATOR_BYPASS_LEVEL;
    public static final ModConfigSpec.IntValue WARNING_COOLDOWN_SECONDS;
    public static final ModConfigSpec.IntValue BLOCKED_PORTAL_RETRY_DELAY_TICKS;
    public static final ModConfigSpec.BooleanValue SHOW_ADVANCEMENT_DESCRIPTIONS;
    public static final ModConfigSpec.BooleanValue SHOW_DIMENSION_UNLOCK_MESSAGES;

    public static final ModConfigSpec.BooleanValue ENABLE_FTB_TEAM_ADVANCEMENT_SHARING;
    public static final ModConfigSpec.BooleanValue SHARE_ONLY_PORTAL_ADVANCEMENTS;
    public static final ModConfigSpec.BooleanValue SHARE_RECIPE_ADVANCEMENTS;
    public static final ModConfigSpec.BooleanValue SYNC_TEAM_ADVANCEMENTS_ON_LOGIN;
    public static final ModConfigSpec.BooleanValue NOTIFY_TEAM_ADVANCEMENT_SHARES;

    public static final ModConfigSpec.ConfigValue<List<? extends String>> DIMENSION_REQUIREMENTS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment(
                "Advancement Portals - common/server configuration",
                "",
                "Dimension gate entry formats:",
                "  Recommended: dimension | ALL | advancement, advancement",
                "  Recommended: dimension | ANY | advancement, advancement",
                "  Legacy:      dimension=[advancement,advancement]",
                "",
                "ALL means every listed advancement is required.",
                "ANY means completing one listed advancement unlocks the dimension.",
                "Advancement IDs use the normal namespace:path format."
        );

        DIMENSION_REQUIREMENTS = builder
                .comment(
                        "Dimension gates. Existing 1.0.x entries remain compatible.",
                        "Examples:",
                        "  minecraft:the_nether | ALL | minecraft:story/mine_diamond, minecraft:story/enchant_item",
                        "  minecraft:the_end | ANY | minecraft:end/kill_dragon, mypack:quests/end_access"
                )
                .defineListAllowEmpty(
                        List.of("dimensionRequirements"),
                        List.of(
                                "minecraft:the_nether | ALL | minecraft:story/enchant_item, minecraft:story/mine_diamond",
                                "minecraft:the_end | ALL | minecraft:nether/obtain_ancient_debris"
                        ),
                        () -> "minecraft:the_end | ALL | minecraft:nether/obtain_ancient_debris",
                        value -> value instanceof String
                );

        builder.push("dimensionGating");

        ENABLE_DIMENSION_GATING = builder
                .comment("Master switch for all dimension portal gating.")
                .define("enabled", true);

        BYPASS_CREATIVE_PLAYERS = builder
                .comment("Allow players in Creative mode to ignore dimension gates.")
                .define("creativePlayersBypassGates", true);

        BYPASS_SPECTATOR_PLAYERS = builder
                .comment("Allow players in Spectator mode to ignore dimension gates.")
                .define("spectatorPlayersBypassGates", true);

        ALLOW_OPERATOR_BYPASS = builder
                .comment("Allow server operators at the configured permission level to ignore gates.")
                .define("operatorsBypassGates", true);

        OPERATOR_BYPASS_LEVEL = builder
                .comment("Permission level required for the operator bypass. Vanilla operator levels are 1 through 4.")
                .defineInRange("operatorBypassPermissionLevel", 2, 1, 4);

        WARNING_COOLDOWN_SECONDS = builder
                .comment("How often a blocked player may receive the portal warning again.")
                .defineInRange("warningCooldownSeconds", 2, 0, 60);

        BLOCKED_PORTAL_RETRY_DELAY_TICKS = builder
                .comment(
                        "Portal cooldown applied after blocked travel. 20 ticks is one second.",
                        "This reduces repeated travel events without making the player wait through",
                        "Minecraft's much longer default post-teleport portal cooldown. Set to 0 to disable."
                )
                .defineInRange("blockedPortalRetryDelayTicks", 20, 0, 200);

        SHOW_ADVANCEMENT_DESCRIPTIONS = builder
                .comment("Show each advancement description beneath its title when portal travel is blocked.")
                .define("showAdvancementDescriptions", true);

        SHOW_DIMENSION_UNLOCK_MESSAGES = builder
                .comment("Tell a player when an earned advancement finishes a dimension gate.")
                .define("showDimensionUnlockMessages", true);

        builder.pop();
        builder.push("ftbTeams");

        ENABLE_FTB_TEAM_ADVANCEMENT_SHARING = builder
                .comment(
                        "Share earned advancements with members of the same FTB Teams party.",
                        "This option is ignored safely when FTB Teams is not installed.",
                        "The sharing system also stores progress for offline party members."
                )
                .define("shareAdvancementsWithTeam", true);

        SHARE_ONLY_PORTAL_ADVANCEMENTS = builder
                .comment(
                        "When true, only advancements referenced by dimensionRequirements are shared.",
                        "When false, all newly earned non-recipe advancements are shared. Portal requirements",
                        "are additionally synchronized from existing player progress when teammates log in or use a portal."
                )
                .define("shareOnlyPortalAdvancements", false);

        SHARE_RECIPE_ADVANCEMENTS = builder
                .comment(
                        "Share recipe-only advancements (IDs under the recipes folder).",
                        "Disabled by default to avoid large amounts of invisible recipe advancement traffic."
                )
                .define("shareRecipeAdvancements", false);

        SYNC_TEAM_ADVANCEMENTS_ON_LOGIN = builder
                .comment("Apply stored team advancement progress whenever a player joins the server.")
                .define("syncTeamAdvancementsOnLogin", true);

        NOTIFY_TEAM_ADVANCEMENT_SHARES = builder
                .comment("Show a small message when an advancement is received from a teammate.")
                .define("notifySharedAdvancements", true);

        builder.pop();
        SPEC = builder.build();
    }

    private Config() {
    }
}

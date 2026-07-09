package net.bandit.advancement_portals.team;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Optional FTB Teams integration kept reflection-only so FTB Teams remains optional. */
public final class FTBTeamsCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FTB_TEAMS_MOD_ID = "ftbteams";

    private static boolean reflectionInitialized;
    private static boolean reflectionAvailable;
    private static boolean failureLogged;

    private static Method apiMethod;
    private static Method isManagerLoadedMethod;
    private static Method getManagerMethod;
    private static Method getTeamForPlayerMethod;
    private static Method getMembersMethod;

    private FTBTeamsCompat() {
    }

    public static boolean isModLoaded() {
        return ModList.get().isLoaded(FTB_TEAMS_MOD_ID);
    }

    public static Set<UUID> getTeamMemberIds(ServerPlayer player) {
        Set<UUID> fallback = new LinkedHashSet<>();
        fallback.add(player.getUUID());

        if (!isModLoaded() || !initializeReflection()) {
            return fallback;
        }

        try {
            Object api = apiMethod.invoke(null);
            if (api == null) {
                return fallback;
            }

            boolean managerLoaded = (boolean) isManagerLoadedMethod.invoke(api);
            if (!managerLoaded) {
                return fallback;
            }

            Object manager = getManagerMethod.invoke(api);
            Object optionalTeam = getTeamForPlayerMethod.invoke(manager, player);
            if (!(optionalTeam instanceof Optional<?> optional) || optional.isEmpty()) {
                return fallback;
            }

            Object team = optional.get();
            Object rawMembers = getMembersMethod.invoke(team);
            if (rawMembers instanceof Iterable<?> members) {
                for (Object member : members) {
                    if (member instanceof UUID uuid) {
                        fallback.add(uuid);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            logFailureOnce("Could not read an FTB Teams party. Team advancement sharing will be skipped for this operation.", exception);
        }

        return fallback;
    }

    private static synchronized boolean initializeReflection() {
        if (reflectionInitialized) {
            return reflectionAvailable;
        }
        reflectionInitialized = true;

        try {
            Class<?> apiClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            Class<?> apiInterfaceClass = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API");
            Class<?> managerClass = Class.forName("dev.ftb.mods.ftbteams.api.TeamManager");
            Class<?> teamClass = Class.forName("dev.ftb.mods.ftbteams.api.Team");

            apiMethod = apiClass.getMethod("api");
            isManagerLoadedMethod = apiInterfaceClass.getMethod("isManagerLoaded");
            getManagerMethod = apiInterfaceClass.getMethod("getManager");
            getTeamForPlayerMethod = managerClass.getMethod("getTeamForPlayer", ServerPlayer.class);
            getMembersMethod = teamClass.getMethod("getMembers");

            reflectionAvailable = true;
            LOGGER.info("FTB Teams detected. Party advancement sharing integration is ready.");
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError exception) {
            reflectionAvailable = false;
            logFailureOnce(
                    "FTB Teams was detected, but its API did not match the expected NeoForge 26.1.2 API. " +
                            "Dimension gating will continue normally without party sharing.",
                    exception
            );
        }

        return reflectionAvailable;
    }

    private static void logFailureOnce(String message, Throwable throwable) {
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.error(message, throwable);
        }
    }
}

package com.kicobicn.TPATools.Commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.kicobicn.TPATools.config.ModConfigs;
import com.kicobicn.TPATools.database.DatabaseManager;
import com.kicobicn.TPATools.util.ModUtils;
import com.kicobicn.TPATools.util.TeleportDelayManager;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GraveHandler {
    private static final Logger LOGGER = LogManager.getLogger("TPAtools");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String JSON_FILE = "tpatools_graves.json";

    private static final Map<UUID, BackHandler.PlayerPosition> gravePositions = new HashMap<>();

    private static void fillPlayerNames() {
        for (Map.Entry<UUID, BackHandler.PlayerPosition> entry : gravePositions.entrySet()) {
            entry.getValue().playerName = ModUtils.resolvePlayerName(entry.getKey(), entry.getValue().playerName);
        }
    }

    // 加载死亡位置
    public static void loadGraves() {
        gravePositions.clear();

        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT * FROM player_graves")) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    BackHandler.PlayerPosition pos = new BackHandler.PlayerPosition(
                            ModUtils.parseIdentifier(rs.getString("dimension")),
                            rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"),
                            rs.getFloat("y_rot"), rs.getFloat("x_rot"));
                    pos.playerName = rs.getString("player_name");
                    gravePositions.put(uuid, pos);
                }
                fillPlayerNames();
                ModConfigs.DebugLog.info("Loaded graves from MySQL");
                return;
            } catch (SQLException e) {
                LOGGER.error("Failed to load graves from MySQL: {}", e.getMessage());
                return;
            }
        }

        Path path = ModConfigs.getSaveDataDir().resolve(JSON_FILE);
        if (!Files.exists(path)) {
            return;
        }
        try {
            String jsonContent = Files.readString(path);
            Map<UUID, BackHandler.PlayerPosition> loadedGraves = GSON.fromJson(
                    jsonContent, new TypeToken<Map<UUID, BackHandler.PlayerPosition>>() {}.getType());
            if (loadedGraves != null) {
                gravePositions.putAll(loadedGraves);
                fillPlayerNames();
                ModConfigs.DebugLog.info("Loaded graves from {}", path);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to load graves: {}", e.getMessage());
        }
    }

    // 保存死亡位置
    public static void saveGraves() {
        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try {
                try (Statement clear = conn.createStatement()) {
                    clear.execute("DELETE FROM player_graves");
                }
                try (PreparedStatement stmt = conn.prepareStatement(
                        "INSERT INTO player_graves (player_uuid, dimension, x, y, z, x_rot, y_rot, player_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                    for (Map.Entry<UUID, BackHandler.PlayerPosition> entry : gravePositions.entrySet()) {
                        BackHandler.PlayerPosition position = entry.getValue();
                        stmt.setString(1, entry.getKey().toString());
                        stmt.setString(2, ModUtils.formatIdentifier(position.dimension));
                        stmt.setDouble(3, position.x);
                        stmt.setDouble(4, position.y);
                        stmt.setDouble(5, position.z);
                        stmt.setFloat(6, position.xRot);
                        stmt.setFloat(7, position.yRot);
                        stmt.setString(8, ModUtils.resolvePlayerName(entry.getKey(), position.playerName));
                        stmt.addBatch();
                    }
                    stmt.executeBatch();
                }
                ModConfigs.DebugLog.info("Saved graves to MySQL");
                return;
            } catch (SQLException e) {
                LOGGER.error("Failed to save graves to MySQL: {}", e.getMessage());
                return;
            }
        }

        try {
            fillPlayerNames();
            Path path = ModConfigs.getSaveDataDir().resolve(JSON_FILE);
            Files.writeString(path, GSON.toJson(gravePositions));
            ModConfigs.DebugLog.info("Saved graves to {}", path);
        } catch (IOException e) {
            LOGGER.error("Failed to save graves: {}", e.getMessage());
        }
    }

    // 注册指令
    public static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        dispatcher.register(
                Commands.literal("grave")
                        .requires(ModConfigs.permissionPredicate("grave"))
                        .executes(context -> {
                            try {
                                ServerPlayer player = context.getSource().getPlayerOrException();
                                ModConfigs.DebugLog.info("Executing /grave command for player: {}", player.getName().getString());

                                if (!validateGrave(player)) {
                                    return 0;
                                }

                                // 与 /back、/home、/warp 一致：统一走传送延迟判定
                                TeleportDelayManager.requestTeleport(player, () -> teleportToGrave(player));
                                return 1;
                            } catch (Exception e) {
                                LOGGER.error("Unexpected error in /grave command", e);
                                context.getSource().sendFailure(Component.literal("An unexpected error occurred."));
                                return 0;
                            }
                        })
        );
    }

    // 玩家死亡时记录位置
    public static void onPlayerDeath(ServerPlayer player) {
        BackHandler.PlayerPosition grave = new BackHandler.PlayerPosition(
                player.level(),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot()
        );
        grave.playerName = player.getName().getString();
        gravePositions.put(player.getUUID(), grave);
        saveGraves();
        ModConfigs.DebugLog.info("Recorded grave for {} at dimension={}, x={}, y={}, z={}",
                player.getName().getString(), player.level().dimension().identifier(),
                player.getX(), player.getY(), player.getZ());
    }

    private static boolean validateGrave(ServerPlayer player) {
        BackHandler.PlayerPosition pos = gravePositions.get(player.getUUID());
        if (pos == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.grave.no_position", "No previous death position recorded!"
            ));
            return false;
        }
        ServerLevel level = player.level().getServer().getLevel(
                ResourceKey.create(Registries.DIMENSION, pos.dimension));
        if (level == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.grave.invalid_dimension", "Invalid dimension for death position!"
            ));
            gravePositions.remove(player.getUUID());
            saveGraves();
            return false;
        }
        return true;
    }

    // 传送到死亡点
    private static int teleportToGrave(ServerPlayer player) {
        BackHandler.PlayerPosition pos = gravePositions.get(player.getUUID());
        if (pos == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.grave.no_position", "No previous death position recorded!"
            ));
            return 0;
        }
        ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, pos.dimension);
        ServerLevel level = player.level().getServer().getLevel(dimensionKey);
        if (level == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.grave.invalid_dimension", "Invalid dimension for death position!"
            ));
            gravePositions.remove(player.getUUID());
            saveGraves();
            return 0;
        }
        BackHandler.recordPosition(player);
        double teleX = pos.x;
        double teleY = pos.y;
        double teleZ = pos.z;
        if (ModConfigs.isSafeTeleport()) {
            BlockPos safePos = ModUtils.findSafeTeleportPosition(level, teleX, teleY, teleZ);
            teleX = safePos.getX() + 0.5;
            teleY = safePos.getY();
            teleZ = safePos.getZ() + 0.5;
        }
        ModUtils.teleportWithAllChains(player, level, teleX, teleY, teleZ, pos.yRot, pos.xRot);
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.grave.success", "Teleported to last death position."
        ));
        ModConfigs.DebugLog.info("Player {} teleported to grave at dimension={}, x={}, y={}, z={}",
                player.getName().getString(), pos.dimension, pos.x, pos.y, pos.z);
        return 1;
    }
}

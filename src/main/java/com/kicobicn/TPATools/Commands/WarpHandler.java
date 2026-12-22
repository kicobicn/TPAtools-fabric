package com.kicobicn.TPATools.Commands;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.kicobicn.TPATools.chat.ModChatMenus;
import com.kicobicn.TPATools.config.ModConfigs;
import com.kicobicn.TPATools.database.DatabaseManager;
import com.kicobicn.TPATools.util.ModUtils;
import com.kicobicn.TPATools.util.SuggestionHelper;
import com.kicobicn.TPATools.util.TeleportDelayManager;
import net.minecraft.commands.CommandPermissionLevels;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

public class WarpHandler {
    
    public static final Map<String, WarpPoint> warpPoints = new HashMap<>();
    private static final Logger LOGGER = LogManager.getLogger("TPAtools");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String JSON_FILE = "tpatools_warps.json";
    
    public static class WarpPoint {
        public final String name;
        public final Identifier dimension;
        public final double x, y, z;
        public final float yRot, xRot;
        /** 地标创建者（UUID + 名字快照）。 */
        public UUID creatorUUID;
        public String creatorName;
        
        public WarpPoint(String name, Identifier dimension, double x, double y, double z, float yRot, float xRot) {
            this.name = name;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yRot = yRot;
            this.xRot = xRot;
        }
    }
    
    private static void fillCreatorNames() {
        for (WarpPoint warp : warpPoints.values()) {
            if (warp.creatorUUID != null) {
                warp.creatorName = ModUtils.resolvePlayerName(warp.creatorUUID, warp.creatorName);
            }
        }
    }

    // 加载 warp 点
    public static void loadWarpPoints() {
        warpPoints.clear();

        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try (PreparedStatement stmt = conn.prepareStatement("SELECT * FROM warp_points");
                 ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("name");
                    Identifier dimension = ModUtils.parseIdentifier(rs.getString("dimension"));
                    WarpPoint warp = new WarpPoint(name, dimension,
                            rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"),
                            rs.getFloat("y_rot"), rs.getFloat("x_rot"));
                    String creatorUuid = rs.getString("creator_uuid");
                    if (creatorUuid != null) {
                        try {
                            warp.creatorUUID = UUID.fromString(creatorUuid);
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    warp.creatorName = rs.getString("creator_name");
                    warpPoints.put(name, warp);
                }
                fillCreatorNames();
                ModConfigs.DebugLog.info("Loaded warp points from MySQL");
                return;
            } catch (SQLException e) {
                LOGGER.error("Failed to load warp points from MySQL: {}", e.getMessage());
                return;
            }
        }

        Path path = ModConfigs.getSaveDataDir().resolve(JSON_FILE);
        if (!Files.exists(path)) {
            return;
        }
        try {
            String jsonContent = Files.readString(path);
            Map<String, WarpPoint> loadedWarps = GSON.fromJson(
                    jsonContent, new TypeToken<Map<String, WarpPoint>>() {}.getType());
            if (loadedWarps != null) {
                warpPoints.putAll(loadedWarps);
                fillCreatorNames();
                ModConfigs.DebugLog.info("Loaded warp points from {}", path);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to load warp points: {}", e.getMessage());
        }
    }

    // 保存 warp 点
    public static void saveWarpPoints() {
        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try {
                try (PreparedStatement clear = conn.prepareStatement("DELETE FROM warp_points")) {
                    clear.executeUpdate();
                }
                try (PreparedStatement stmt = conn.prepareStatement(
                        "INSERT INTO warp_points (name, dimension, x, y, z, x_rot, y_rot, creator_uuid, creator_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    for (Map.Entry<String, WarpPoint> entry : warpPoints.entrySet()) {
                        WarpPoint warp = entry.getValue();
                        stmt.setString(1, warp.name);
                        stmt.setString(2, ModUtils.formatIdentifier(warp.dimension));
                        stmt.setDouble(3, warp.x);
                        stmt.setDouble(4, warp.y);
                        stmt.setDouble(5, warp.z);
                        stmt.setFloat(6, warp.xRot);
                        stmt.setFloat(7, warp.yRot);
                        stmt.setString(8, warp.creatorUUID != null ? warp.creatorUUID.toString() : null);
                        stmt.setString(9, warp.creatorName);
                        stmt.addBatch();
                    }
                    stmt.executeBatch();
                }
                ModConfigs.DebugLog.info("Saved warp points to MySQL");
                return;
            } catch (SQLException e) {
                LOGGER.error("Failed to save warp points to MySQL: {}", e.getMessage());
                return;
            }
        }

        try {
            fillCreatorNames();
            Path path = ModConfigs.getSaveDataDir().resolve(JSON_FILE);
            Files.writeString(path, GSON.toJson(warpPoints));
            ModConfigs.DebugLog.info("Saved warp points to {}", path);
        } catch (IOException e) {
            LOGGER.error("Failed to save warp points: {}", e.getMessage());
        }
    }
    
    // Tab补全：warp 点名称
    private static final SuggestionProvider<CommandSourceStack> WARP_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        String remaining = builder.getRemaining().toLowerCase();
        for (String warpName : warpPoints.keySet()) {
            if (warpName.toLowerCase().startsWith(remaining)) {
                builder.suggest(warpName);
            }
        }
        return builder.buildFuture();
    });

    public static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {

        dispatcher.register(
                Commands.literal("warp")
                        .requires(ModConfigs.permissionPredicate("warp"))
                        .executes(context ->{
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            ModChatMenus.showWarpMenu(player);
                            return 1;
                        })
                        .then(Commands.literal("set")
                                .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .executes(context -> {
                                            try {
                                                ServerPlayer player = context.getSource().getPlayerOrException();
                                                String name = cleanWarpName(StringArgument.getString(context, "name"));
                                                return setWarp(player, name);
                                            } catch (CommandSyntaxException e) {
                                                ModConfigs.DebugLog.error("Failed to parse /warp set: {}", e.getMessage());
                                                context.getSource().sendFailure(Component.literal("Invalid warp name."));
                                                return 0;
                                            } catch (Exception e) {
                                                ModConfigs.DebugLog.error("Unexpected error in /warp set: ", e);
                                                context.getSource().sendFailure(Component.literal("An unexpected error occurred."));
                                                return 0;
                                            }
                                        })))
                        .then(Commands.literal("tp")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(WARP_SUGGESTIONS)
                                        .executes(context -> {
                                            try {
                                                ServerPlayer player = context.getSource().getPlayerOrException();
                                                String name = cleanWarpName(StringArgument.getString(context, "name"));
                                                if (!validateWarpExists(player, name)) {
                                                    return 0;
                                                }

                                                TeleportDelayManager.requestTeleport(player, () -> teleportToWarp(player, name));
                                                return 1;
                                            } catch (CommandSyntaxException e) {
                                                ModConfigs.DebugLog.error("Failed to parse /warp tp: {}", e.getMessage());
                                                context.getSource().sendFailure(Component.literal("Invalid warp name."));
                                                return 0;
                                            } catch (Exception e) {
                                                ModConfigs.DebugLog.error("Unexpected error in /warp tp: ", e);
                                                context.getSource().sendFailure(Component.literal("An unexpected error occurred."));
                                                return 0;
                                            }
                                        })))
                        .then(Commands.literal("list")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.showWarpList(player, 0);
                                    return 1;
                                })
                                .then(Commands.literal("page")
                                        .then(Commands.argument("page", IntegerArgument.integer(0))
                                                .executes(context -> {
                                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                                    int page = IntegerArgument.getInteger(context, "page");
                                                    ModChatMenus.showWarpList(player, page);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("remove")
                                .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(WARP_SUGGESTIONS)
                                        .executes(context -> {
                                            try {
                                                ServerPlayer player = context.getSource().getPlayerOrException();
                                                String name = cleanWarpName(StringArgument.getString(context, "name"));
                                                return removeWarp(player, name);
                                            } catch (CommandSyntaxException e) {
                                                ModConfigs.DebugLog.error("Failed to parse /warp remove: {}", e.getMessage());
                                                context.getSource().sendFailure(Component.literal("Invalid warp name."));
                                                return 0;
                                            } catch (Exception e) {
                                                ModConfigs.DebugLog.error("Unexpected error in /warp remove: ", e);
                                                context.getSource().sendFailure(Component.literal("An unexpected error occurred."));
                                                return 0;
                                            }
                                        })))
        );

        // 快捷代指：/warps 无参打开列表，/warps <地标名> 等同于 /warp tp <地标名>（支持中文/空格）
        dispatcher.register(
                Commands.literal("warps")
                        .requires(ModConfigs.permissionPredicate("warp"))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            ModChatMenus.showWarpList(player, 0);
                            return 1;
                        })
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .suggests(WARP_SUGGESTIONS)
                                .executes(context -> {
                                    try {
                                        ServerPlayer player = context.getSource().getPlayerOrException();
                                        String name = cleanWarpName(StringArgument.getString(context, "name"));
                                        if (!validateWarpExists(player, name)) {
                                            return 0;
                                        }
                                        TeleportDelayManager.requestTeleport(player, () -> teleportToWarp(player, name));
                                        return 1;
                                    } catch (Exception e) {
                                        ModConfigs.DebugLog.error("Unexpected error in /warps: ", e);
                                        context.getSource().sendFailure(ModUtils.translateWithFallback(
                                                "command.tpatools.error", "An unexpected error occurred while executing the command."));
                                        return 0;
                                    }
                                }))
        );
        dispatcher.register(
                Commands.literal("setwarp")
                        .requires(ModConfigs.permissionPredicate("warp"))
                        .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    return setWarp(player, cleanWarpName(StringArgument.getString(context, "name")));
                                }))
        );
        dispatcher.register(
                Commands.literal("delwarp")
                        .requires(ModConfigs.permissionPredicate("warp"))
                        .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .suggests(WARP_SUGGESTIONS)
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    return removeWarp(player, cleanWarpName(StringArgument.getString(context, "name")));
                                }))
        );
    }
    
    private static String cleanWarpName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return s;
    }

    private static boolean isValidWarpName(String name) {
        if (name == null || name.isBlank() || name.length() > 50) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == '"' || c == '\\') {
                return false;
            }
        }
        return true;
    }

    private static int setWarp(ServerPlayer player, String name) {
        if (name == null || name.isBlank()) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.empty_name", "Warp name cannot be empty!"));
            return 0;
        }
        if (!isValidWarpName(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.invalid_name",
                    "Warp name is invalid! Avoid quotes, backslashes and control characters, and keep it within 50 characters."));
            return 0;
        }
        if (warpPoints.size() >= ModConfigs.getMaxWarpCount()) {
            player.sendSystemMessage(
                    ModUtils.translateWithFallback(
                    "command.tpatools.warp.limit_exceeded", "Warp limit exceeded! Maximum allowed: %s", ModConfigs.getMaxWarpCount()
            ));
            return 0;
        }
        
        if (warpPoints.containsKey(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.name_exists", "Warp point '%s' already exists!", name
            ));
            return 0;
        }
        
        WarpPoint warp = new WarpPoint(name, player.level().dimension().identifier(),
                player.getX(), player.getY(), player.getZ(), 
                player.getYRot(), player.getXRot());
        warp.creatorUUID = player.getUUID();
        warp.creatorName = player.getName().getString();
        warpPoints.put(name, warp);
        saveWarpPoints();
        
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.warp.set", "Warp point '%s' set at your current position.", name
        ));
        ModConfigs.DebugLog.info("Player {} set warp point {} at dimension={}, x={}, y={}, z={}",
                player.getName().getString(), name, player.level().dimension().identifier(),
                player.getX(), player.getY(), player.getZ());
        return 1;
    }
    
    private static int teleportToWarp(ServerPlayer player, String name) {
        WarpPoint warp = warpPoints.get(name);
        if (warp == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.not_found", "Warp point '%s' not found!", name
            ));
            return 0;
        }

        MinecraftServer server = player.level().getServer();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, warp.dimension));
        if (level == null) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.invalid_dimension", "Invalid dimension for warp point '%s'!", name
            ));
            return 0;
        }
        
        BackHandler.recordPosition(player);
        ModUtils.teleportWithAllChains(player, level, warp.x, warp.y, warp.z, warp.yRot, warp.xRot);
        
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.warp.teleported", "Teleported to warp point '%s'.", name
        ));
        ModConfigs.DebugLog.info("Player {} teleported to warp point {} at dimension={}, x={}, y={}, z={}",
                player.getName().getString(), name, warp.dimension,
                warp.x, warp.y, warp.z);
        return 1;
    }
    
    private static int removeWarp(ServerPlayer player, String name) {
        if (!warpPoints.containsKey(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.not_found", "Warp point '%s' not found!", name
            ));
            return 0;
        }
        
        warpPoints.remove(name);
        saveWarpPoints();
        
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.warp.removed", "Warp point '%s' removed.", name
        ));
        ModConfigs.DebugLog.info("Player {} removed warp point {}", player.getName().getString(), name);
        return 1;
    }

    private static boolean validateWarpExists(ServerPlayer player, String name) {
        if (!warpPoints.containsKey(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.warp.not_found",
                    "Warp point '%s' not found!",
                    name
            ));
            return false;
        }
        return true;
    }

}
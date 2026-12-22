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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class HomeHandler {
    public static final Map<UUID, Map<String, Home>> playerHomes = new ConcurrentHashMap<>();
    public static final Map<String, Map<String, PublicHomeInfo>> publicHomesByOwner = new ConcurrentHashMap<>();
    private static final Logger LOGGER = LogManager.getLogger("TPAtools");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    //PublicHomeInfo 类，用于存储公开家的 UUID 和用户名
    public static class PublicHomeInfo {
        public UUID ownerUUID;
        public String ownerName;
        public String homeName;
        public PublicHomeInfo(UUID ownerUUID, String ownerName, String homeName) {
            this.ownerUUID = ownerUUID;
            this.ownerName = ownerName;
            this.homeName = homeName;
        }
    }

    private static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);

    public static class Home {
        public static class Position {
            public double x, y, z;
            public float xRot, yRot;
            public Identifier dimension; // 确认类型为 Identifier
            public Position(double x, double y, double z, float xRot, float yRot, Identifier dimension) {
                this.x = x; this.y = y; this.z = z;
                this.xRot = xRot; this.yRot = yRot; this.dimension = dimension;
            }
        }
        public Position position;
        public List<UUID> sharedPlayers;
        /** 分享玩家的 UUID → 玩家名快照，解决离线时 UUID 无法转玩家名的问题。 */
        public Map<UUID, String> sharedPlayerNames = new HashMap<>();
        /** 家园主人的名字快照。 */
        public String ownerName;

        public Home(Position position, List<UUID> sharedPlayers) {
            this.position = position;
            this.sharedPlayers = sharedPlayers != null ? sharedPlayers : new ArrayList<>();
        }

        public void addSharedPlayer(UUID uuid, String name) {
            if (!sharedPlayers.contains(uuid)) {
                sharedPlayers.add(uuid);
            }
            if (name != null) {
                sharedPlayerNames.put(uuid, name);
            }
        }

        public void removeSharedPlayer(UUID uuid) {
            sharedPlayers.remove(uuid);
            sharedPlayerNames.remove(uuid);
        }

        public void clearSharedPlayers() {
            sharedPlayers.clear();
            sharedPlayerNames.clear();
        }
    }
    //邀请系统
    private static final Map<String, Long> inviteCooldowns = new ConcurrentHashMap<>();
    private static final Map<UUID, List<InviteRequest>> pendingInvites = new ConcurrentHashMap<>();

    public static class InviteRequest {
        public final UUID senderUUID;
        public final String senderName;
        public final String homeName;
        public final long timestamp;

        public InviteRequest(UUID senderUUID, String senderName, String homeName) {
            this.senderUUID = senderUUID;
            this.senderName = senderName;
            this.homeName = homeName;
            this.timestamp = System.currentTimeMillis();
        }
    }

    /** 玩家当前收到的待处理家园邀请（返回副本，菜单/指令只读使用）。 */
    public static List<InviteRequest> getPendingInvites(ServerPlayer player) {
        List<InviteRequest> invites = pendingInvites.get(player.getUUID());
        if (invites == null || invites.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(invites);
    }

    /** 补齐并同步家园主人名与分享玩家名（兼容旧数据中只有 UUID 的情况）。 */
    public static void fillHomeNames() {
        for (Map.Entry<UUID, Map<String, Home>> ownerEntry : playerHomes.entrySet()) {
            UUID ownerUUID = ownerEntry.getKey();
            for (Home home : ownerEntry.getValue().values()) {
                home.ownerName = ModUtils.resolvePlayerName(ownerUUID, home.ownerName);
                if (home.sharedPlayers == null) {
                    home.sharedPlayers = new ArrayList<>();
                }
                if (home.sharedPlayerNames == null) {
                    home.sharedPlayerNames = new HashMap<>();
                }
                home.sharedPlayerNames.keySet().retainAll(home.sharedPlayers);
                for (UUID shared : home.sharedPlayers) {
                    home.sharedPlayerNames.put(shared, ModUtils.resolvePlayerName(shared, home.sharedPlayerNames.get(shared)));
                }
            }
        }
    }

    // ==================== 持久化 ====================
    public static void loadHomes() {
        playerHomes.clear();
        publicHomesByOwner.clear();

        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try {
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT * FROM player_homes")) {
                    while (rs.next()) {
                        UUID playerUUID = UUID.fromString(rs.getString("player_uuid"));
                        String homeName = rs.getString("home_name");
                        Identifier dimension = ModUtils.parseIdentifier(rs.getString("dimension"));
                        Home.Position pos = new Home.Position(
                                rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z"),
                                rs.getFloat("x_rot"), rs.getFloat("y_rot"), dimension);
                        Home loadedHome = new Home(pos, new ArrayList<>());
                        loadedHome.ownerName = rs.getString("owner_name");
                        playerHomes.computeIfAbsent(playerUUID, k -> new HashMap<>())
                                .put(homeName, loadedHome);
                    }
                }

                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT * FROM home_shares")) {
                    while (rs.next()) {
                        UUID playerUUID = UUID.fromString(rs.getString("player_uuid"));
                        String homeName = rs.getString("home_name");
                        UUID sharedWith = UUID.fromString(rs.getString("shared_with"));
                        String sharedName = rs.getString("shared_name");
                        Map<String, Home> homes = playerHomes.get(playerUUID);
                        Home home = homes == null ? null : homes.get(homeName);
                        if (home != null) {
                            home.addSharedPlayer(sharedWith, sharedName);
                        }
                    }
                }

                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT * FROM public_homes")) {
                    while (rs.next()) {
                        UUID ownerUUID = UUID.fromString(rs.getString("player_uuid"));
                        String ownerName = rs.getString("player_name");
                        String homeName = rs.getString("home_name");
                        publicHomesByOwner.computeIfAbsent(ownerUUID.toString(), k -> new HashMap<>())
                                .put(homeName, new PublicHomeInfo(ownerUUID, ownerName, homeName));
                    }
                }
                ModConfigs.DebugLog.info("Loaded homes and public homes from MySQL");
                fillHomeNames();
                return;
            } catch (SQLException | RuntimeException e) {
                LOGGER.error("Failed to load homes from MySQL: {}", e.getMessage());
                return;
            }
        }

        Path path = ModConfigs.getSaveDataDir().resolve("tpatools_homes.json");
        if (!Files.exists(path)) {
            return;
        }
        try {
            String jsonContent = Files.readString(path);
            Map<String, Object> data = GSON.fromJson(jsonContent, new TypeToken<Map<String, Object>>() {}.getType());
            if (data == null) {
                return;
            }
            Map<UUID, Map<String, Home>> loadedHomes = GSON.fromJson(
                    GSON.toJson(data.get("playerHomes")), new TypeToken<Map<UUID, Map<String, Home>>>() {}.getType());
            if (loadedHomes != null) {
                playerHomes.putAll(loadedHomes);
            }
            Map<String, Map<String, PublicHomeInfo>> loadedPublicHomes = GSON.fromJson(
                    GSON.toJson(data.get("publicHomesByOwner")),
                    new TypeToken<Map<String, Map<String, PublicHomeInfo>>>() {}.getType());
            if (loadedPublicHomes != null) {
                publicHomesByOwner.putAll(loadedPublicHomes);
            }
            fillHomeNames();
            ModConfigs.DebugLog.info("Loaded homes and public homes from {}", path);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to load homes: {}", e.getMessage());
        }
    }

    public static void saveHomes() {
        fillHomeNames();
        Connection conn = DatabaseManager.getConnection();
        if (conn != null) {
            try {
                // 先删子表再删主表，避免外键约束报错
                try (Statement clear = conn.createStatement()) {
                    clear.executeUpdate("DELETE FROM home_shares");
                    clear.executeUpdate("DELETE FROM public_homes");
                    clear.executeUpdate("DELETE FROM player_homes");
                }

                try (PreparedStatement homeStmt = conn.prepareStatement(
                             "INSERT INTO player_homes (player_uuid, home_name, dimension, x, y, z, x_rot, y_rot, owner_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)");
                     PreparedStatement shareStmt = conn.prepareStatement(
                             "INSERT INTO home_shares (player_uuid, home_name, shared_with, shared_name) VALUES (?, ?, ?, ?)");
                     PreparedStatement publicStmt = conn.prepareStatement(
                             "INSERT INTO public_homes (player_uuid, player_name, home_name) VALUES (?, ?, ?)")) {

                    for (Map.Entry<UUID, Map<String, Home>> playerEntry : playerHomes.entrySet()) {
                        UUID playerUUID = playerEntry.getKey();
                        for (Map.Entry<String, Home> homeEntry : playerEntry.getValue().entrySet()) {
                            String homeName = homeEntry.getKey();
                            Home home = homeEntry.getValue();

                            homeStmt.setString(1, playerUUID.toString());
                            homeStmt.setString(2, homeName);
                            homeStmt.setString(3, ModUtils.formatIdentifier(home.position.dimension));
                            homeStmt.setDouble(4, home.position.x);
                            homeStmt.setDouble(5, home.position.y);
                            homeStmt.setDouble(6, home.position.z);
                            homeStmt.setFloat(7, home.position.xRot);
                            homeStmt.setFloat(8, home.position.yRot);
                            homeStmt.setString(9, ModUtils.resolvePlayerName(playerUUID, home.ownerName));
                            homeStmt.addBatch();

                            for (UUID sharedWith : home.sharedPlayers) {
                                shareStmt.setString(1, playerUUID.toString());
                                shareStmt.setString(2, homeName);
                                shareStmt.setString(3, sharedWith.toString());
                                shareStmt.setString(4, ModUtils.resolvePlayerName(sharedWith,
                                        home.sharedPlayerNames != null ? home.sharedPlayerNames.get(sharedWith) : null));
                                shareStmt.addBatch();
                            }
                        }
                    }

                    for (Map.Entry<String, Map<String, PublicHomeInfo>> ownerEntry : publicHomesByOwner.entrySet()) {
                        for (Map.Entry<String, PublicHomeInfo> homeEntry : ownerEntry.getValue().entrySet()) {
                            PublicHomeInfo info = homeEntry.getValue();
                            publicStmt.setString(1, info.ownerUUID.toString());
                            publicStmt.setString(2, info.ownerName == null ? "Unknown" : info.ownerName);
                            publicStmt.setString(3, homeEntry.getKey());
                            publicStmt.addBatch();
                        }
                    }

                    homeStmt.executeBatch();
                    shareStmt.executeBatch();
                    publicStmt.executeBatch();
                }
                ModConfigs.DebugLog.info("Saved homes and public homes to MySQL");
                return;
            } catch (SQLException e) {
                LOGGER.error("Failed to save homes to MySQL: {}", e.getMessage());
                return;
            }
        }

        try {
            Path path = ModConfigs.getSaveDataDir().resolve("tpatools_homes.json");
            MinecraftServer server = ModConfigs.getServer();
            Map<String, Object> data = new HashMap<>();
            data.put("playerHomes", playerHomes);

            Map<String, Map<String, PublicHomeInfo>> publicHomesData = new HashMap<>();
            for (Map.Entry<String, Map<String, PublicHomeInfo>> ownerEntry : publicHomesByOwner.entrySet()) {
                String ownerUUID = ownerEntry.getKey();
                Map<String, PublicHomeInfo> ownerPublicHomes = new HashMap<>();
                for (Map.Entry<String, PublicHomeInfo> homeEntry : ownerEntry.getValue().entrySet()) {
                    String homeName = homeEntry.getKey();
                    PublicHomeInfo info = homeEntry.getValue();
                    String ownerName = info.ownerName != null ? info.ownerName
                            : (server != null && server.services().nameToIdCache() != null
                                    ? server.services().nameToIdCache().get(UUID.fromString(ownerUUID))
                                            .map(NameAndId::name).orElse("Unknown")
                                    : "Unknown");
                    ownerPublicHomes.put(homeName, new PublicHomeInfo(UUID.fromString(ownerUUID), ownerName, homeName));
                }
                publicHomesData.put(ownerUUID, ownerPublicHomes);
            }
            data.put("publicHomesByOwner", publicHomesData);

            Files.writeString(path, GSON.toJson(data));
            ModConfigs.DebugLog.info("Saved homes and public homes to {}", path);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to save homes: {}", e.getMessage());
        }
    }

    // Tab补全：玩家自己的家
    private static final SuggestionProvider<CommandSourceStack> OWN_HOME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        String remaining = builder.getRemaining().toLowerCase();
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes != null) {
            for (String homeName : homes.keySet()) {
                if (homeName.toLowerCase().startsWith(remaining)) {
                    builder.suggest(homeName);
                }
            }
        }
        return builder.buildFuture();
    });
    // Tab补全：公开的家
    private static final SuggestionProvider<CommandSourceStack> PUBLIC_HOME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        try {
            String remaining = builder.getRemaining().toLowerCase();
            Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());

            if (ownerPublicHomes != null) {
                for (String homeName : ownerPublicHomes.keySet()) {
                    if (homeName.toLowerCase().startsWith(remaining)) {
                        builder.suggest(homeName);
                    }
                }
            }
            return builder.buildFuture();
        } catch (RuntimeException e) {
            return builder.buildFuture();
        }
    });

    // Tab补全：非公开的家
    private static final SuggestionProvider<CommandSourceStack> NON_PUBLIC_HOME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        try {
            String remaining = builder.getRemaining().toLowerCase();
            Map<String, Home> homes = playerHomes.get(player.getUUID());
            Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());

            if (homes != null) {
                for (String homeName : homes.keySet()) {
                    if (ownerPublicHomes == null || !ownerPublicHomes.containsKey(homeName)) {
                        if (homeName.toLowerCase().startsWith(remaining)) {
                            builder.suggest(homeName);
                        }
                    }
                }
            }
            return builder.buildFuture();
        } catch (RuntimeException e) {
            return builder.buildFuture();
        }
    });

    // Tab补全：可访问的家（自己的）
    private static final SuggestionProvider<CommandSourceStack> ACCESSIBLE_HOME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        try {
            String remaining = builder.getRemaining().toLowerCase();
            Map<String, Home> homes = playerHomes.get(player.getUUID());
            if (homes != null) {
                for (String homeName : homes.keySet()) {
                    if (homeName.toLowerCase().startsWith(remaining)) {
                        builder.suggest(homeName);
                    }
                }
            }
            return builder.buildFuture();
        } catch (RuntimeException e) {
            ModConfigs.DebugLog.error("Failed to provide suggestions for /home tp: {}", e.getMessage());
            return builder.buildFuture();
        }
    });


    // Tab补全：/home otherhome 的 playername:homename
    private static final SuggestionProvider<CommandSourceStack> OTHER_HOME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        try {

            // 处理公开家园
            for (Map.Entry<String, Map<String, PublicHomeInfo>> ownerEntry : publicHomesByOwner.entrySet()) {
                String ownerUUIDStr = ownerEntry.getKey();
                Map<String, PublicHomeInfo> ownerHomes = ownerEntry.getValue();
                UUID ownerUUID = UUID.fromString(ownerUUIDStr);
                for (Map.Entry<String, PublicHomeInfo> homeEntry : ownerHomes.entrySet()) {
                    String ownerName = ModUtils.resolvePlayerName(ownerUUID, homeEntry.getValue().ownerName);
                    builder.suggest(ownerName + ":" + homeEntry.getKey());
                }
            }

            // 处理私有分享的家园
            for (Map.Entry<UUID, Map<String, Home>> entry : playerHomes.entrySet()) {
                UUID ownerUUID = entry.getKey();
                if (!ownerUUID.equals(player.getUUID())) {
                    for (Map.Entry<String, Home> homeEntry : entry.getValue().entrySet()) {
                        if (homeEntry.getValue().sharedPlayers.contains(player.getUUID())) {
                            String ownerName = ModUtils.resolvePlayerName(ownerUUID, homeEntry.getValue().ownerName);
                            builder.suggest(ownerName + ":" + homeEntry.getKey());
                        }
                    }
                }
            }
            return builder.buildFuture();
        } catch (RuntimeException e) {
            ModConfigs.DebugLog.error("Failed to provide suggestions for /home otherhome: {}", e.getMessage());
            return builder.buildFuture();
        }
    });


    // Tab补全：/home sharelist 的 in/out 参数
    private static final SuggestionProvider<CommandSourceStack> SHARELIST_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        String remaining = builder.getRemaining().toLowerCase();
        if ("in".startsWith(remaining)) {
            builder.suggest("in");
        }
        if ("out".startsWith(remaining)) {
            builder.suggest("out");
        }
        return builder.buildFuture();
    });

    // Tab 补全：/home unshare 的玩家名（支持离线玩家）
    private static final SuggestionProvider<CommandSourceStack> PLAYER_NAME_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        try {
            if (server != null) {
                // 从 playerHomes 获取所有 UUID，转换为玩家名
                for (UUID uuid : playerHomes.keySet()) {
                    server.services().nameToIdCache().get(uuid)
                            .map(NameAndId::name)
                            .ifPresent(builder::suggest);
                }
            }
            return builder.buildFuture();
        } catch (RuntimeException e) {
            ModConfigs.DebugLog.error("Failed to provide player name suggestions: {}", e.getMessage());
            return builder.buildFuture();
        }
    });


    // ==================== 参数解析辅助（支持中文 / 带空格的名字） ====================

    /** 去掉两端空白与可选的双引号 */
    private static String cleanArg(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        return s;
    }

    private static boolean hasSharedPlayerNamed(Home home, String name) {
        if (home == null || name == null) {
            return false;
        }
        for (String sharedName : home.sharedPlayerNames.values()) {
            if (sharedName != null && sharedName.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    /** 在线玩家名补全（排除自己），用于 /home share 与 /home invite 的 player 参数。 */
    private static final SuggestionProvider<CommandSourceStack> ONLINE_PLAYER_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        String prefix = builder.getRemaining().toLowerCase();
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (online.getUUID().equals(player.getUUID())) {
                continue;
            }
            String name = online.getName().getString();
            if (name.toLowerCase().startsWith(prefix)) {
                builder.suggest(name);
            }
        }
        return builder.buildFuture();
    });

    /** /home unshare 第一个参数补全：自己的家名 + 在线玩家名 + 已分享过的玩家名（含离线）。 */
    private static final SuggestionProvider<CommandSourceStack> UNSHARE_FIRST_ARG_SUGGESTIONS = SuggestionHelper.forPlayer((server, player, builder) -> {
        String remaining = builder.getRemaining().toLowerCase();
        Set<String> names = new LinkedHashSet<>();
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes != null) {
            for (Map.Entry<String, Home> entry : homes.entrySet()) {
                if (entry.getKey().toLowerCase().startsWith(remaining)) {
                    names.add(entry.getKey());
                }
                if (entry.getValue().sharedPlayerNames != null) {
                    for (String sharedName : entry.getValue().sharedPlayerNames.values()) {
                        if (sharedName != null && sharedName.toLowerCase().startsWith(remaining)) {
                            names.add(sharedName);
                        }
                    }
                }
            }
        }
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            String name = online.getName().getString();
            if (name.toLowerCase().startsWith(remaining)) {
                names.add(name);
            }
        }
        for (String name : names) {
            builder.suggest(name);
        }
        return builder.buildFuture();
    });

    /** /home rename 的两个参数：优先按“已存在的家名”切分，兼容名字里带空格 */
    private static String[] splitRenameArgs(String raw, ServerPlayer player) {
        String s = raw == null ? "" : raw.trim();
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes != null) {
            for (int split = s.length() - 1; split > 0; split--) {
                if (s.charAt(split) != ' ') {
                    continue;
                }
                String oldName = cleanArg(s.substring(0, split));
                String newName = cleanArg(s.substring(split + 1));
                if (!oldName.isEmpty() && !newName.isEmpty() && homes.containsKey(oldName)) {
                    return new String[]{oldName, newName};
                }
            }
        }
        int idx = s.indexOf(' ');
        if (idx <= 0) {
            return null;
        }
        String oldName = cleanArg(s.substring(0, idx));
        String newName = cleanArg(s.substring(idx + 1));
        if (oldName.isEmpty() || newName.isEmpty()) {
            return null;
        }
        return new String[]{oldName, newName};
    }

    public static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {

        dispatcher.register(
                Commands.literal("home")
                        .requires(ModConfigs.permissionPredicate("home"))
                        .executes(context ->{
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            ModChatMenus.HomeMenus.showHomeMenu(player);
                            return 1;
                        })
                        .then(Commands.literal("tp")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(ACCESSIBLE_HOME_SUGGESTIONS)
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String homeName = cleanArg(StringArgument.getString(context, "name"));

                                            if (!validateHomeAccessible(player, homeName)) {
                                                return 0;
                                            }

                                            TeleportDelayManager.requestTeleport(player, () -> teleportToHome(player, homeName));
                                            return 1;
                                        })))
                        .then(Commands.literal("set")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .executes(context -> setHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name"))))))
                        .then(Commands.literal("list")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.HomeMenus.showOwnHomesList(player, 0);  // 显示玩家自己的家列表，第0页
                                    return 1;
                                })
                                .then(Commands.literal("page")
                                        .then(Commands.argument("page", IntegerArgument.integer(0))
                                                .executes(context -> {
                                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                                    int page = IntegerArgument.getInteger(context, "page");
                                                    ModChatMenus.HomeMenus.showOwnHomesList(player, page);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(OWN_HOME_SUGGESTIONS)
                                        .executes(context -> removeHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name"))))))
                        .then(Commands.literal("rename")
                                .then(Commands.argument("args", StringArgument.greedyString())
                                        .suggests(OWN_HOME_SUGGESTIONS)
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String[] parts = splitRenameArgs(StringArgument.getString(context, "args"), player);
                                            if (parts == null) {
                                                player.sendSystemMessage(ModUtils.translateWithFallback(
                                                        "command.tpatools.arg.usage_home_rename",
                                                        "Usage: /home rename <old name> <new name>"));
                                                return 0;
                                            }
                                            return renameHome(player, parts[0], parts[1]);
                                        })))
                        .then(Commands.literal("share")
                                .then(Commands.argument("player", StringArgument.string())
                                        .suggests(ONLINE_PLAYER_SUGGESTIONS)
                                        .executes(context -> {
                                            // 单参数是家名：打开玩家选择器
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String token = cleanArg(StringArgument.getString(context, "player"));
                                            Map<String, Home> homes = playerHomes.get(player.getUUID());
                                            if (homes != null && homes.containsKey(token)) {
                                                ModChatMenus.HomeMenus.showHomePlayerSelector(player, "share", token, 0);
                                                return 1;
                                            }
                                            player.sendSystemMessage(ModUtils.translateWithFallback(
                                                    "command.tpatools.arg.usage_home_share",
                                                    "Usage: /home share <player> <homename>"));
                                            return 0;
                                        })
                                        .then(Commands.argument("homename", StringArgument.greedyString())
                                                .suggests(OWN_HOME_SUGGESTIONS)
                                                .executes(context -> {
                                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                                    String targetName = cleanArg(StringArgument.getString(context, "player"));
                                                    String homeName = cleanArg(StringArgument.getString(context, "homename"));
                                                    ServerPlayer target = player.level().getServer().getPlayerList().getPlayerByName(targetName);
                                                    if (target == null) {
                                                        player.sendSystemMessage(ModUtils.translateWithFallback(
                                                                "command.tpatools.arg.player_not_found",
                                                                "Player %s is not found or not online.", targetName));
                                                        return 0;
                                                    }
                                                    return shareHome(player, homeName, target);
                                                }))))
                        .then(Commands.literal("public")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(NON_PUBLIC_HOME_SUGGESTIONS)
                                        .executes(context -> setPublicHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name"))))))
                        .then(Commands.literal("private")
                                .then(Commands.argument("name", StringArgument.greedyString())
                                        .suggests(PUBLIC_HOME_SUGGESTIONS)
                                        .executes(context -> setPrivateHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name"))))))
                        .then(Commands.literal("otherhome")
                                .then(Commands.argument("home", StringArgument.greedyString())
                                        .suggests(OTHER_HOME_SUGGESTIONS)
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String homeArg = cleanArg(StringArgument.getString(context, "home"));

                                            if (!validateOtherHomeExists(player, homeArg)) {
                                                return 0;
                                            }

                                            TeleportDelayManager.requestTeleport(player, () -> teleportToOtherHome(player, homeArg));
                                            return 1;
                                        })))
                        .then(Commands.literal("otherlist")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.HomeMenus.showPublicHomesList(player, 0);
                                    return 1;
                                })
                                .then(Commands.literal("page")
                                        .then(Commands.argument("page", IntegerArgument.integer(0))
                                                .executes(context -> {
                                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                                    int page = IntegerArgument.getInteger(context, "page");
                                                    ModChatMenus.HomeMenus.showPublicHomesList(player, page);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("sharelist")
                                .then(Commands.argument("type", StringArgument.string())
                                        .suggests(SHARELIST_SUGGESTIONS)
                                        .executes(context -> {  // /home sharelist <type> 指令
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String type = StringArgument.getString(context, "type");
                                            if ("out".equals(type)) {
                                                ModChatMenus.HomeMenus.showSharedOutList(player, 0);  // 显示分享出去的家，第0页
                                            } else if ("in".equals(type)) {
                                                ModChatMenus.HomeMenus.showSharedInList(player, 0);  // 显示分享给自己的家，第0页
                                            }
                                            return 1;
                                        })
                                        .then(Commands.literal("page")
                                                .then(Commands.argument("page", IntegerArgument.integer(0))
                                                        .executes(context -> {
                                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                                            String type = StringArgument.getString(context, "type");
                                                            int page = IntegerArgument.getInteger(context, "page");
                                                            if ("out".equals(type)) {
                                                                ModChatMenus.HomeMenus.showSharedOutList(player, page);
                                                            } else if ("in".equals(type)) {
                                                                ModChatMenus.HomeMenus.showSharedInList(player, page);
                                                            }
                                                            return 1;
                                                        })))))
                        .then(Commands.literal("unshare")
                                .then(Commands.argument("player", StringArgument.string())
                                        .suggests(UNSHARE_FIRST_ARG_SUGGESTIONS)
                                        .executes(context -> {
                                            // 单参数：按家名处理，取消该家的全部分享
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String token = cleanArg(StringArgument.getString(context, "player"));
                                            return unshareHome(player, token, null);
                                        })
                                        .then(Commands.argument("homename", StringArgument.greedyString())
                                                .suggests(OWN_HOME_SUGGESTIONS)
                                                .executes(context -> {
                                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                                    String first = cleanArg(StringArgument.getString(context, "player"));
                                                    String homeName = cleanArg(StringArgument.getString(context, "homename"));
                                                    Map<String, Home> homes = playerHomes.get(player.getUUID());
                                                    String combined = cleanArg(first + " " + homeName);
                                                    // 兼容带空格的家名：形如 "my home" 时按“取消该家全部共享”处理
                                                    if (homes != null && homes.containsKey(combined)
                                                            && (!homes.containsKey(homeName)
                                                                    || !hasSharedPlayerNamed(homes.get(homeName), first))) {
                                                        return unshareHome(player, combined, null);
                                                    }
                                                    return unshareHome(player, homeName, first);
                                                })))
                                // 单家名分支：贪婪参数，支持未加引号的中文/带空格家名（取消全部分享）
                                .then(Commands.argument("homename", StringArgument.greedyString())
                                        .suggests(OWN_HOME_SUGGESTIONS)
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            String homeName = cleanArg(StringArgument.getString(context, "homename"));
                                            return unshareHome(player, homeName, null);
                                        })))
                        .then(Commands.literal("invite")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.HomeMenus.showInvitesMenu(player);
                                    return 1;
                                })
                                .then(Commands.literal("requests")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.HomeMenus.showInvitesMenu(player);
                                            return 1;
                                        }))
                                .then(Commands.literal("invite")
                                        .then(Commands.argument("player", StringArgument.string())
                                                .suggests(ONLINE_PLAYER_SUGGESTIONS)
                                                .executes(context -> {
                                                    // 单参数是家名：打开玩家选择器
                                                    ServerPlayer sender = context.getSource().getPlayerOrException();
                                                    String token = cleanArg(StringArgument.getString(context, "player"));
                                                    Map<String, Home> homes = playerHomes.get(sender.getUUID());
                                                    if (homes != null && homes.containsKey(token)) {
                                                        ModChatMenus.HomeMenus.showHomePlayerSelector(sender, "invite", token, 0);
                                                        return 1;
                                                    }
                                                    sender.sendSystemMessage(ModUtils.translateWithFallback(
                                                            "command.tpatools.arg.usage_home_invite",
                                                            "Usage: /home invite invite <player> <homename>"));
                                                    return 0;
                                                })
                                                .then(Commands.argument("homename", StringArgument.greedyString())
                                                        .suggests(OWN_HOME_SUGGESTIONS)
                                                        .executes(context -> {
                                                            ServerPlayer sender = context.getSource().getPlayerOrException();
                                                            String targetName = cleanArg(StringArgument.getString(context, "player"));
                                                            String homeName = cleanArg(StringArgument.getString(context, "homename"));
                                                            ServerPlayer target = sender.level().getServer().getPlayerList().getPlayerByName(targetName);
                                                            if (target == null) {
                                                                sender.sendSystemMessage(ModUtils.translateWithFallback(
                                                                        "command.tpatools.arg.player_not_found",
                                                                        "Player %s is not found or not online.", targetName));
                                                                return 0;
                                                            }
                                                            return sendInvite(context.getSource(), sender, target, homeName);
                                                        }))))
                                .then(Commands.literal("cancel")
                                        .then(Commands.argument("playername", EntityArgument.player())
                                                .executes(context -> {
                                                    ServerPlayer sender = context.getSource().getPlayerOrException();
                                                    ServerPlayer target = EntityArgument.getPlayer(context, "playername");
                                                    return cancelInvite(context.getSource(), sender, target);
                                                }))
                                        .executes(context -> {
                                            ServerPlayer sender = context.getSource().getPlayerOrException();
                                            return cancelAllInvites(context.getSource(), sender);
                                        }))
                                .then(Commands.literal("accept")
                                        .then(Commands.argument("playername", EntityArgument.player())
                                                .executes(context -> {
                                                    ServerPlayer receiver = context.getSource().getPlayerOrException();
                                                    ServerPlayer sender = EntityArgument.getPlayer(context, "playername");
                                                    return acceptInvite(context.getSource(), receiver, sender);
                                                }))
                                        .executes(context -> {
                                            ServerPlayer receiver = context.getSource().getPlayerOrException();
                                            return acceptLatestInvite(context.getSource(), receiver);
                                        }))
                                .then(Commands.literal("deny")
                                        .then(Commands.argument("playername", EntityArgument.player())
                                                .executes(context -> {
                                                    ServerPlayer receiver = context.getSource().getPlayerOrException();
                                                    ServerPlayer sender = EntityArgument.getPlayer(context, "playername");
                                                    return denyInvite(context.getSource(), receiver, sender);
                                                }))
                                        .executes(context -> {
                                            ServerPlayer receiver = context.getSource().getPlayerOrException();
                                            return denyLatestInvite(context.getSource(), receiver);
                                        })))


        );

        // 快捷代指：/homes 无参打开列表，/homes <家名> 等同于 /home tp <家名>（支持中文/空格）
        dispatcher.register(
                Commands.literal("homes")
                        .requires(ModConfigs.permissionPredicate("home"))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            ModChatMenus.HomeMenus.showOwnHomesList(player, 0);
                            return 1;
                        })
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .suggests(ACCESSIBLE_HOME_SUGGESTIONS)
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    String homeName = cleanArg(StringArgument.getString(context, "name"));
                                    if (!validateHomeAccessible(player, homeName)) {
                                        return 0;
                                    }
                                    TeleportDelayManager.requestTeleport(player, () -> teleportToHome(player, homeName));
                                    return 1;
                                }))
        );
        dispatcher.register(
                Commands.literal("sethome")
                        .requires(ModConfigs.permissionPredicate("home"))
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .executes(context -> setHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name")))))
        );
        dispatcher.register(
                Commands.literal("delhome")
                        .requires(ModConfigs.permissionPredicate("home"))
                        .then(Commands.argument("name", StringArgument.greedyString())
                                .suggests(OWN_HOME_SUGGESTIONS)
                                .executes(context -> removeHome(context.getSource().getPlayerOrException(), cleanArg(StringArgument.getString(context, "name")))))
        );
    }

    private static int setHome(ServerPlayer player, String homeName) {
        homeName = cleanArg(homeName);
        if (homeName.isEmpty()) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.empty_name", "Home name cannot be empty!"
            ));
            return 0;
        }
        Map<String, Home> homes = playerHomes.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
        if (homes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.name_exists", "A home named %s already exists!", homeName
            ));
            return 0;
        }
        if (homes.size() >= ModConfigs.getMaxHomes()) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.limit_exceeded", "You have reached the maximum number of homes (%s)!", ModConfigs.getMaxHomes()
            ));
            return 0;
        }
        Identifier dimension = player.level().dimension().identifier();
        Home.Position position = new Home.Position(
                player.getX(), player.getY(), player.getZ(),
                player.getXRot(), player.getYRot(), dimension
        );
        Home newHome = new Home(position, new ArrayList<>());
        newHome.ownerName = player.getName().getString();
        homes.put(homeName, newHome);
        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.set", "Home %s set at your current position.", homeName
        ));
        ModConfigs.DebugLog.info("Player {} set home {} at {}", player.getName().getString(), homeName, dimension);
        return 1;
    }


    private static int teleportToHome(ServerPlayer player, String name) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes != null && homes.containsKey(name)) {
            Home home = homes.get(name);
            ServerLevel level = player.level().getServer().getLevel(ResourceKey.create(
                    Registries.DIMENSION, home.position.dimension));
            if (level == null) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_dimension", "Invalid dimension for home %s!", name
                ));
                return 0;
            }
            BackHandler.recordPosition(player);
            double teleX = home.position.x;
            double teleY = home.position.y;
            double teleZ = home.position.z;
            if (ModConfigs.isSafeTeleport()) {
                net.minecraft.core.BlockPos safePos = ModUtils.findSafeTeleportPosition(level, teleX, teleY, teleZ);
                teleX = safePos.getX() + 0.5;
                teleY = safePos.getY();
                teleZ = safePos.getZ() + 0.5;
            }
            ModUtils.teleportWithAllChains(player, level, teleX, teleY, teleZ, home.position.yRot, home.position.xRot);
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.teleported", "Teleported to home %s.", name
            ));
            ModConfigs.DebugLog.info("Player {} teleported to home {} at dimension={}, x={}, y={}, z={}",
                    player.getName().getString(), name, home.position.dimension,
                    home.position.x, home.position.y, home.position.z);
            return 1;
        }
        return teleportToOtherHome(player, name);
    }


    private static int removeHome(ServerPlayer player, String name) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", name
            ));
            return 0;
        }

        homes.remove(name);

        // 同时从公开家园列表中移除
        Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());
        if (ownerPublicHomes != null) {
            ownerPublicHomes.remove(name);
            if (ownerPublicHomes.isEmpty()) {
                publicHomesByOwner.remove(player.getUUID().toString());
            }
        }

        if (homes.isEmpty()) {
            playerHomes.remove(player.getUUID());
        }

        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.removed", "Home %s removed.", name
        ));
        ModConfigs.DebugLog.info("Player {} removed home {}", player.getName().getString(), name);
        return 1;
    }

    private static int renameHome(ServerPlayer player, String oldName, String newName) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(oldName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", oldName
            ));
            return 0;
        }
        if (homes.containsKey(newName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.name_exists", "A home named %s already exists!", newName
            ));
            return 0;
        }

        Home home = homes.remove(oldName);
        homes.put(newName, home);

        // 更新公开家园列表中的名称（如果这个家园是公开的）
        Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());
        if (ownerPublicHomes != null && ownerPublicHomes.containsKey(oldName)) {
            PublicHomeInfo info = ownerPublicHomes.remove(oldName);
            // 使用三个参数的构造函数
            ownerPublicHomes.put(newName, new PublicHomeInfo(info.ownerUUID, info.ownerName, newName));
        }

        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.renamed", "Home %s renamed to %s.", oldName, newName
        ));
        ModConfigs.DebugLog.info("Player {} renamed home {} to {}", player.getName().getString(), oldName, newName);
        return 1;
    }


    private static int shareHome(ServerPlayer player, String name, ServerPlayer target) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(name)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", name
            ));
            return 0;
        }
        Home home = homes.get(name);
        if (home.sharedPlayers.contains(target.getUUID())) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.already_shared", "Home %s is already shared with %s!", name, target.getName()
            ));
            return 0;
        }
        home.addSharedPlayer(target.getUUID(), target.getName().getString());
        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.shared", "Home %s shared with %s.", name, target.getName()
        ));
        target.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.shared_received", "%s shared their home %s with you.", player.getName(), name
        ));
        ModConfigs.DebugLog.info("Player {} shared home {} with {}", player.getName().getString(), name, target.getName().getString());
        return 1;
    }

    //unshareHome 方法
    private static int unshareHome(ServerPlayer player, String homeName, String targetPlayerName) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", homeName
            ));
            return 0;
        }
        Home home = homes.get(homeName);
        if (targetPlayerName == null) {
            if (home.sharedPlayers.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.unshare.no_players", "Home %s is not shared with anyone!", homeName
                ));
                return 0;
            }
            home.clearSharedPlayers();
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.unshare.all", "Removed sharing of home %s for all players.", homeName
            ));
            saveHomes();
            return 1;
        } else {
            MinecraftServer server = player.level().getServer();
            // 优先使用家园记录里保存的玩家名（支持未在线玩家），其次查询服务器名字缓存
            UUID targetUUID = null;
            String resolvedName = targetPlayerName;
            if (home.sharedPlayerNames != null) {
                for (Map.Entry<UUID, String> entry : home.sharedPlayerNames.entrySet()) {
                    if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(targetPlayerName)) {
                        targetUUID = entry.getKey();
                        resolvedName = entry.getValue();
                        break;
                    }
                }
            }
            if (targetUUID == null) {
                Optional<NameAndId> id = server.services().nameToIdCache().get(targetPlayerName);
                if (id.isPresent()) {
                    targetUUID = id.get().id();
                    resolvedName = id.get().name();
                }
            }
            if (targetUUID == null) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.unshare.player_not_found", "Player %s not found!", targetPlayerName
                ));
                return 0;
            }
            if (!home.sharedPlayers.contains(targetUUID)) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.unshare.no_share", "Home %s is not shared with %s!", homeName, targetPlayerName
                ));
                return 0;
            }
            home.removeSharedPlayer(targetUUID);
            targetPlayerName = resolvedName;
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.unshare.player", "Removed sharing of home %s with %s.", homeName, targetPlayerName
            ));
            ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetUUID);
            if (targetPlayer != null) {
                targetPlayer.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.unshare.notify", "%s has removed sharing of their home %s with you.", player.getName().getString(), homeName
                ));
            }
            saveHomes();
            return 1;
        }
    }


    private static int setPublicHome(ServerPlayer player, String homeName) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", homeName
            ));
            return 0;
        }

        // 检查是否已经是公开的
        Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());
        if (ownerPublicHomes != null && ownerPublicHomes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.already_public", "Home %s is already public!", homeName
            ));
            return 0;
        }

        // 添加公开家园信息 - 使用三个参数的构造函数
        String ownerName = player.getName().getString();
        PublicHomeInfo info = new PublicHomeInfo(player.getUUID(), ownerName, homeName);

        // 使用玩家UUID作为外层键，家园名称作为内层键
        publicHomesByOwner.computeIfAbsent(player.getUUID().toString(), k -> new HashMap<>())
                .put(homeName, info);

        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.publicized", "Home %s is now public.", homeName
        ));
        ModConfigs.DebugLog.info("Player {} set home {} as public.", player.getName().getString(), homeName);
        return 1;
    }

    private static int setPrivateHome(ServerPlayer player, String homeName) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes == null || !homes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_found", "Home %s not found!", homeName
            ));
            return 0;
        }

        Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(player.getUUID().toString());
        if (ownerPublicHomes == null || !ownerPublicHomes.containsKey(homeName)) {
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.not_public", "Home %s is not public!", homeName
            ));
            return 0;
        }

        // 移除公开家园信息
        ownerPublicHomes.remove(homeName);
        if (ownerPublicHomes.isEmpty()) {
            publicHomesByOwner.remove(player.getUUID().toString());
        }

        saveHomes();
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.privatized", "Home %s is no longer public.", homeName
        ));
        ModConfigs.DebugLog.info("Player {} set home {} as private.", player.getName().getString(), homeName);
        return 1;
    }

    private static int teleportToOtherHome(ServerPlayer player, String homeArg) {
        try {
            String[] parts = homeArg.split(":", 2);
            if (parts.length != 2) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_format", "Invalid format! Use playername:homename."
                ));
                return 0;
            }
            String ownerName = parts[0];
            String homeName = parts[1];

            Optional<NameAndId> id = player.level().getServer().services().nameToIdCache().get(ownerName);
            if (id.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found", "Home %s not found or not accessible!", homeArg
                ));
                return 0;
            }
            UUID ownerUUID = id.get().id();

            // 检查是否是公开家园
            Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(ownerUUID.toString());
            boolean isPublic = ownerPublicHomes != null && ownerPublicHomes.containsKey(homeName);

            // 检查是否是分享的家园
            Map<String, Home> homes = playerHomes.get(ownerUUID);
            if (homes == null || !homes.containsKey(homeName)) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found", "Home %s not found or not accessible!", homeArg
                ));
                return 0;
            }
            Home home = homes.get(homeName);

            if (!isPublic && !home.sharedPlayers.contains(player.getUUID())) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found", "Home %s not found or not accessible!", homeArg
                ));
                return 0;
            }

            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, home.position.dimension);
            ServerLevel targetLevel = player.level().getServer().getLevel(dimensionKey);
            if (targetLevel == null) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_dimension", "Invalid dimension for home %s!", homeArg
                ));
                return 0;
            }
            BackHandler.recordPosition(player);
            double teleX = home.position.x;
            double teleY = home.position.y;
            double teleZ = home.position.z;
            if (ModConfigs.isSafeTeleport()) {
                net.minecraft.core.BlockPos safePos = ModUtils.findSafeTeleportPosition(targetLevel, teleX, teleY, teleZ);
                teleX = safePos.getX() + 0.5;
                teleY = safePos.getY();
                teleZ = safePos.getZ() + 0.5;
            }
            ModUtils.teleportWithAllChains(player, targetLevel, teleX, teleY, teleZ,
                    home.position.yRot, home.position.xRot);
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.other_teleported", "Teleported to %s's home %s.", ownerName, homeName
            ));
            ModConfigs.DebugLog.info("Player {} teleported to {}'s home {}", player.getName().getString(), ownerName, homeName);
            return 1;
        } catch (Exception e) {
            ModConfigs.DebugLog.error("Error executing /home otherhome {}: {}", homeArg, e.getMessage());
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.error", "An unexpected error occurred while executing the command."
            ));
            return 0;
        }
    }

    private static int sendInvite(CommandSourceStack source, ServerPlayer sender, ServerPlayer target, String homeName) {
        if (sender.getUUID().equals(target.getUUID())) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.self", "You cannot invite yourself!"));
            return 0;
        }
        if (ModUtils.isCarpetFakePlayer(target) && !ModConfigs.isFakePlayerActionAllowed(sender)) {
            source.sendFailure(ModUtils.translateWithFallback(
                    "command.tpatools.fakeplayer.no_permission",
                    "You do not have permission to teleport Carpet fake players."));
            return 0;
        }

        String cooldownKey = sender.getUUID() + ":" + target.getUUID();
        long currentTime = System.currentTimeMillis();
        long lastInviteTime = inviteCooldowns.getOrDefault(cooldownKey, 0L);
        long cooldownMs = ModConfigs.getHomeInviteCooldown() * 1000L;

        // 清理已过期的冷却记录，避免长期运行后无限增长
        inviteCooldowns.entrySet().removeIf(entry -> currentTime - entry.getValue() > Math.max(cooldownMs, 60_000L));

        if (currentTime - lastInviteTime < cooldownMs) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.cooldown", "Please wait before sending another invite!"));
            return 0;
        }

        Map<String, Home> senderHomes = playerHomes.get(sender.getUUID());
        if (senderHomes == null || !senderHomes.containsKey(homeName)) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_home", "You don't have a home with that name!"));
            return 0;
        }

        // 检查是否已有相同邀请，如果存在则重置超时时间
        List<InviteRequest> existingInvites = pendingInvites.computeIfAbsent(target.getUUID(), k -> new ArrayList<>());
        boolean foundExisting = false;
        for (int i = 0; i < existingInvites.size(); i++) {
            InviteRequest req = existingInvites.get(i);
            if (req.senderUUID.equals(sender.getUUID()) && req.homeName.equals(homeName)) {
                existingInvites.set(i, new InviteRequest(sender.getUUID(), sender.getName().getString(), homeName));
                foundExisting = true;
                break;
            }
        }

        if (!foundExisting) {
            existingInvites.add(new InviteRequest(sender.getUUID(), sender.getName().getString(), homeName));
        }

        inviteCooldowns.put(cooldownKey, currentTime);

        // Carpet 模组假人：自动接受邀请
        if (ModUtils.isCarpetFakePlayer(target)) {
            ModConfigs.DebugLog.info("Carpet fake player {} auto-accepted home invite '{}' from {}",
                    target.getName().getString(), homeName, sender.getName().getString());
            return acceptInvite(target.createCommandSourceStack(), target, sender);
        }

        MutableComponent senderMsg = Component.literal("")
                .append(ModUtils.translateWithFallback("command.tpatools.home.invite.send_success", "An invitation to visit the home '%s' has been sent to %s.", target.getName().getString(), homeName)
                        .withStyle(ChatFormatting.GRAY))
                .append(ModChatMenus.createI18nButton(
                        "menu.tpatools.home.button.cancel_invite",
                        "menu.tpatools.home.hover.cancel_invite",
                        "/home invite cancel " + target.getName().getString(),
                        ChatFormatting.RED,
                        true
                ));

        sender.sendSystemMessage(senderMsg);

        MutableComponent targetMsg = ModUtils.translateWithFallback("command.tpatools.home.invite.receive_info", "%s invites you to visit their home '%s'.", sender.getName().getString(), homeName)
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal("  "))
                .append(ModChatMenus.createI18nButton(
                        "menu.tpatools.home.button.accept",
                        "menu.tpatools.home.hover.accept",
                        "/home invite accept " + sender.getName().getString(),
                        ChatFormatting.GREEN,
                        true
                ))
                .append(Component.literal(" "))
                .append(ModChatMenus.createI18nButton(
                        "menu.tpatools.home.button.deny",
                        "menu.tpatools.home.hover.deny",
                        "/home invite deny " + sender.getName().getString(),
                        ChatFormatting.RED,
                        true
                ));

        target.sendSystemMessage(targetMsg);

        // 设置超时
        long timeoutMs = ModConfigs.getHomeInviteTimeout() * 1000L;
        scheduler.schedule(() -> {
            UUID targetUUID = target.getUUID();
            List<InviteRequest> invites = pendingInvites.get(targetUUID);
            if (invites != null) {
                // 找到即将超时的邀请请求，并发送超时提醒
                for (Iterator<InviteRequest> iterator = invites.iterator(); iterator.hasNext();) {
                    InviteRequest req = iterator.next();
                    if (req.senderUUID.equals(sender.getUUID()) && req.homeName.equals(homeName)) {
                        // 发送超时提醒给发送方
                        ServerPlayer timeoutSender = sender.level().getServer().getPlayerList().getPlayer(sender.getUUID());
                        if (timeoutSender != null) {
                            timeoutSender.sendSystemMessage(ModUtils.translateWithFallback(
                                    "command.tpatools.home.invite.timeout", 
                                    "Your invite to %s for home '%s' has timed out.", 
                                    target.getName(), homeName));
                        }

                        // 发送超时提醒给接收方
                        ServerPlayer timeoutTarget = target.level().getServer().getPlayerList().getPlayer(target.getUUID());
                        if (timeoutTarget != null) {
                            timeoutTarget.sendSystemMessage(ModUtils.translateWithFallback(
                                    "command.tpatools.home.invite.timeout_received", 
                                    "The invite from %s to their home '%s' has timed out.", 
                                    sender.getName(), homeName));
                        }

                        // 移除超时的邀请
                        iterator.remove();
                        break;
                    }
                }
                if (invites.isEmpty()) {
                    pendingInvites.remove(targetUUID);
                }
            }
        }, timeoutMs, TimeUnit.MILLISECONDS);

        return 1;
    }

    private static int cancelInvite(CommandSourceStack source, ServerPlayer sender, ServerPlayer target) {
        List<InviteRequest> invites = pendingInvites.get(target.getUUID());
        if (invites == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_pending", "No pending invites to cancel."));
            return 0;
        }

        invites.removeIf(req -> req.senderUUID.equals(sender.getUUID()));
        if (invites.isEmpty()) {
            pendingInvites.remove(target.getUUID());
        }

        source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.cancelled", "Invite to %s has been cancelled.", target.getName().getString()), true);
        return 1;
    }

    private static int cancelAllInvites(CommandSourceStack source, ServerPlayer sender) {
        boolean cancelledAny = false;

        for (Iterator<Map.Entry<UUID, List<InviteRequest>>> it = pendingInvites.entrySet().iterator(); it.hasNext();) {
            Map.Entry<UUID, List<InviteRequest>> entry = it.next();
            List<InviteRequest> invites = entry.getValue();
            int before = invites.size();
            invites.removeIf(req -> req.senderUUID.equals(sender.getUUID()));
            if (invites.size() < before) {
                cancelledAny = true;
            }
            if (invites.isEmpty()) {
                it.remove();
            }
        }

        if (cancelledAny) {
            source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.cancelled_all", "All pending invites have been cancelled."), true);
        } else {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_pending", "No pending invites to cancel."));
        }

        return cancelledAny ? 1 : 0;
    }

    private static int acceptInvite(CommandSourceStack source, ServerPlayer receiver, ServerPlayer sender) {
        List<InviteRequest> invites = pendingInvites.get(receiver.getUUID());
        if (invites == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_from_player", "No pending invites from that player."));
            return 0;
        }

        InviteRequest foundInvite = null;
        for (InviteRequest req : invites) {
            if (req.senderUUID.equals(sender.getUUID())) {
                foundInvite = req;
                break;
            }
        }

        if (foundInvite == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_from_player", "No pending invite from that player."));
            return 0;
        }

        // 传送玩家
        Map<String, Home> senderHomes = playerHomes.get(foundInvite.senderUUID);
        if (senderHomes == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_home_exists", "The sender's homes no longer exist!"));
            return 0;
        }

        Home senderHome = senderHomes.get(foundInvite.homeName);
        if (senderHome == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.home_no_exists", "The home no longer exists!"));
            return 0;
        }

        BackHandler.recordPosition(receiver);
        final Home acceptedHome = senderHome;
        TeleportDelayManager.requestTeleport(receiver, () -> teleportPlayer(receiver,
                acceptedHome.position.x, acceptedHome.position.y, acceptedHome.position.z,
                acceptedHome.position.dimension));

        // 移除邀请
        invites.remove(foundInvite);
        if (invites.isEmpty()) {
            pendingInvites.remove(receiver.getUUID());
        }

        final String homeNameFinal = foundInvite.homeName;

        source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.accepted", "Invite accepted! Teleporting to %s.", homeNameFinal), true);
        sender.sendSystemMessage(ModUtils.translateWithFallback("command.tpatools.home.invite.accepted_by", "Your teleport request was accepted by %s!", receiver.getName()));
        return 1;
    }

    private static int acceptLatestInvite(CommandSourceStack source, ServerPlayer receiver) {
        List<InviteRequest> invites = pendingInvites.get(receiver.getUUID());
        if (invites == null || invites.isEmpty()) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_invites", "No pending invites."));
            return 0;
        }

        // 找到最新的邀请
        InviteRequest latestInvite = invites.get(0);
        for (InviteRequest req : invites) {
            if (req.timestamp > latestInvite.timestamp) {
                latestInvite = req;
            }
        }

        // 传送玩家
        Map<String, Home> senderHomes = playerHomes.get(latestInvite.senderUUID);
        if (senderHomes == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_home_exists", "The sender's homes no longer exist!"));
            return 0;
        }

        Home senderHome = senderHomes.get(latestInvite.homeName);
        if (senderHome == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.home_no_exists", "The home no longer exists!"));
            return 0;
        }

        BackHandler.recordPosition(receiver);
        final Home acceptedHome = senderHome;
        TeleportDelayManager.requestTeleport(receiver, () -> teleportPlayer(receiver,
                acceptedHome.position.x, acceptedHome.position.y, acceptedHome.position.z,
                acceptedHome.position.dimension));

        // 移除邀请
        invites.remove(latestInvite);
        if (invites.isEmpty()) {
            pendingInvites.remove(receiver.getUUID());
        }


        final String homeNameFinal = latestInvite.homeName;

        source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.accepted", "Invite accepted! Teleporting to %s.", homeNameFinal), true);
        ServerPlayer latestInviteSender = receiver.level().getServer().getPlayerList().getPlayer(latestInvite.senderUUID);
        if (latestInviteSender != null) {
            latestInviteSender.sendSystemMessage(ModUtils.translateWithFallback("command.tpatools.home.invite.accepted_by", "Your teleport request was accepted by %s!", receiver.getName()));
        }

        return 1;
    }

    private static int denyInvite(CommandSourceStack source, ServerPlayer receiver, ServerPlayer sender) {
        List<InviteRequest> invites = pendingInvites.get(receiver.getUUID());
        if (invites == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_from_player", "No pending invites from that player."));
            return 0;
        }

        InviteRequest foundInvite = null;
        for (InviteRequest req : invites) {
            if (req.senderUUID.equals(sender.getUUID())) {
                foundInvite = req;
                break;
            }
        }

        if (foundInvite == null) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_from_player", "No pending invite from that player."));
            return 0;
        }

        // 移除邀请
        invites.remove(foundInvite);
        if (invites.isEmpty()) {
            pendingInvites.remove(receiver.getUUID());
        }

        final String homeNameFinal = foundInvite.homeName;

        source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.denied", "Invite from %s denied.",
                sender.getName().getString()), true);
        sender.sendSystemMessage(ModUtils.translateWithFallback("command.tpatools.tpa.denied_by", "%s denied your invite to %s.",
                receiver.getName(), homeNameFinal));

        return 1;
    }

    private static int denyLatestInvite(CommandSourceStack source, ServerPlayer receiver) {
        List<InviteRequest> invites = pendingInvites.get(receiver.getUUID());
        if (invites == null || invites.isEmpty()) {
            source.sendFailure(ModUtils.translateWithFallback("command.tpatools.home.invite.no_invites", "No pending invites."));
            return 0;
        }

        // 找到最新的邀请
        InviteRequest latestInvite = invites.get(0);
        for (InviteRequest req : invites) {
            if (req.timestamp > latestInvite.timestamp) {
                latestInvite = req;
            }
        }

        // 移除邀请
        invites.remove(latestInvite);
        if (invites.isEmpty()) {
            pendingInvites.remove(receiver.getUUID());
        }

        final String homeNameFinal = latestInvite.homeName;
        final String senderNameFinal = latestInvite.senderName;

        source.sendSuccess(() -> ModUtils.translateWithFallback("command.tpatools.home.invite.denied", "Invite from %s denied.",
                senderNameFinal), true);
        ServerPlayer latestInviteSender = receiver.level().getServer().getPlayerList().getPlayer(latestInvite.senderUUID);
        if (latestInviteSender != null) {
            latestInviteSender.sendSystemMessage(ModUtils.translateWithFallback("command.tpatools.tpa.denied_by", "%s denied your invite to %s.", receiver.getName(), homeNameFinal));
        }

        return 1;
    }

    private static void teleportPlayer(ServerPlayer player, double x, double y, double z, Identifier dimension) {
        ServerLevel targetLevel = player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (targetLevel != null) {
            double teleX = x;
            double teleY = y;
            double teleZ = z;
            if (ModConfigs.isSafeTeleport()) {
                net.minecraft.core.BlockPos safePos = ModUtils.findSafeTeleportPosition(targetLevel, teleX, teleY, teleZ);
                teleX = safePos.getX() + 0.5;
                teleY = safePos.getY();
                teleZ = safePos.getZ() + 0.5;
            }
            // 使用支持骑乘链和拴绳链的传送方法
            ModUtils.teleportWithAllChains(player, targetLevel, teleX, teleY, teleZ, player.getYRot(), player.getXRot());
        } else {
            player.sendSystemMessage(ModUtils.translateWithFallback("command.tpatools.home.invite.teleport_failed", "Failed to teleport: invalid dimension.").withStyle(ChatFormatting.RED));
        }
    }

    private static boolean validateHomeAccessible(ServerPlayer player, String homeName) {
        Map<String, Home> homes = playerHomes.get(player.getUUID());
        if (homes != null && homes.containsKey(homeName)) {
            Home home = homes.get(homeName);
            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, home.position.dimension);
            ServerLevel targetLevel = player.level().getServer().getLevel(dimensionKey);
            if (targetLevel == null) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_dimension",
                        "Invalid dimension for home %s!",
                        homeName
                ));
                return false;
            }
            return true;
        }
        // 不是自己的家：支持用 玩家名:家名 访问公开或分享给自己的家
        if (homeName.indexOf(':') >= 0) {
            return validateOtherHomeExists(player, homeName);
        }
        player.sendSystemMessage(ModUtils.translateWithFallback(
                "command.tpatools.home.not_found",
                "Home %s not found!",
                homeName
        ));
        return false;
    }
    private static boolean validateOtherHomeExists(ServerPlayer player, String homeArg) {
        try {
            String[] parts = homeArg.split(":", 2);
            if (parts.length != 2) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_format",
                        "Invalid format! Use playername:homename."
                ));
                return false;
            }
            String ownerName = parts[0];
            String homeName = parts[1];
            Optional<NameAndId> id = player.level().getServer().services().nameToIdCache().get(ownerName);
            if (id.isEmpty()) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found",
                        "Home %s not found or not accessible!",
                        homeArg
                ));
                return false;
            }
            UUID ownerUUID = id.get().id();
            Map<String, PublicHomeInfo> ownerPublicHomes = publicHomesByOwner.get(ownerUUID.toString());
            boolean isPublic = ownerPublicHomes != null && ownerPublicHomes.containsKey(homeName);
            Map<String, Home> homes = playerHomes.get(ownerUUID);
            if (homes == null || !homes.containsKey(homeName)) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found",
                        "Home %s not found or not accessible!",
                        homeArg
                ));
                return false;
            }
            Home home = homes.get(homeName);
            if (!isPublic && !home.sharedPlayers.contains(player.getUUID())) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.other_not_found",
                        "Home %s not found or not accessible!",
                        homeArg
                ));
                return false;
            }
            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, home.position.dimension);
            ServerLevel targetLevel = player.level().getServer().getLevel(dimensionKey);
            if (targetLevel == null) {
                player.sendSystemMessage(ModUtils.translateWithFallback(
                        "command.tpatools.home.invalid_dimension",
                        "Invalid dimension for home %s!",
                        homeArg
                ));
                return false;
            }
            return true;
        } catch (Exception e) {
            ModConfigs.DebugLog.error("Error validating other home {}: {}", homeArg, e.getMessage());
            player.sendSystemMessage(ModUtils.translateWithFallback(
                    "command.tpatools.home.validation_error",
                    "Error validating home!"
            ));
            return false;
        }
    }


//    public static void onServerStopping() {
//        scheduler.shutdown();
//    }
}
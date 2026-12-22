package com.kicobicn.TPATools.config;

import com.kicobicn.TPATools.Commands.TPAHandler;
import com.kicobicn.TPATools.chat.ModChatMenus;
import com.kicobicn.TPATools.util.ModUtils;
import com.kicobicn.TPATools.util.SuggestionHelper;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.world.level.storage.LevelResource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;

public class ModConfigs {
    private static final Logger LOGGER = LogManager.getLogger("TPAtools");

    // ==================== 配置字段（可变 + 持久化） ====================
    private static final Gson CONFIG_GSON = new GsonBuilder().setPrettyPrinting().create();

    private static int waitSeconds = 30;
    private static boolean debugMode = false;
    private static int maxHomes = 2;
    private static int homeInviteCooldown = 0;
    private static int homeInviteTimeout = 30;
    private static boolean allowTeleportRideEntity = false;
    private static String databaseType = "json";
    private static String mysqlHost = "localhost";
    private static int mysqlPort = 3306;
    private static String mysqlDatabase = "tpatools";
    private static String mysqlUsername = "root";
    private static String mysqlPassword = "";
    private static int rtpScope = 100000;
    private static int rtpCooldownTime = 30;
    private static int rtpMaxAttempts = 50;
    private static int rtpMinY = -64;
    private static int rtpMaxY = 320;
    private static int maxWarpCount = 3;
    private static long cooldownTime = 3 * 1000L;
    private static String defaultLanguage = "zh_cn";
    private static boolean safeTeleport = true;
    private static boolean teleportNeedTime = false;
    private static int teleportDelayTime = 3;
    private static String menuStyle = "chat";
    private static String fakePlayerPermission = "all";

    public static final String MENU_STYLE_CHAT = "chat";
    public static final String MENU_STYLE_CHEST = "chest";
    public static final String FAKE_PLAYER_ALL = "all";
    public static final String FAKE_PLAYER_OPS = "ops";
    public static final String FAKE_PLAYER_WHITELIST = "whitelist";
    private static final String WHITELIST_FILE = "tpatools_whitelist.json";

    /** 假人权限白名单条目（同时保存 UUID 与玩家名）。 */
    public static class WhitelistEntry {
        public String uuid;
        public String name;

        public WhitelistEntry() {
        }

        public WhitelistEntry(String uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }
    }

    private static final List<WhitelistEntry> fakePlayerWhitelist = new ArrayList<>();

    // ==================== Getters ====================
    public static int getWaitSeconds() { return waitSeconds; }
    public static int getMaxHomes() { return maxHomes; }
    public static int getHomeInviteCooldown() { return homeInviteCooldown; }
    public static int getHomeInviteTimeout() { return homeInviteTimeout; }
    public static boolean isAllowTeleportRideEntity() { return allowTeleportRideEntity; }
    public static String getDatabaseType() { return databaseType; }
    public static String getMysqlHost() { return mysqlHost; }
    public static int getMysqlPort() { return mysqlPort; }
    public static String getMysqlDatabase() { return mysqlDatabase; }
    public static String getMysqlUsername() { return mysqlUsername; }
    public static String getMysqlPassword() { return mysqlPassword; }
    public static int getRtpScope() { return rtpScope; }
    public static int getRtpCooldownTime() { return rtpCooldownTime; }
    public static int getRtpMaxAttempts() { return rtpMaxAttempts; }
    public static int getRtpMinY() { return rtpMinY; }
    public static int getRtpMaxY() { return rtpMaxY; }
    public static int getMaxWarpCount() { return maxWarpCount; }
    public static long getCooldownTime() { return cooldownTime; }
    public static String getDefaultLanguage() { return defaultLanguage; }
    public static boolean isDebugEnabled() { return debugMode; }
    public static boolean isSafeTeleport() { return safeTeleport; }
    public static boolean isTeleportNeedTime() { return teleportNeedTime; }
    public static int getTeleportDelayTime() { return teleportDelayTime; }
    public static String getMenuStyle() { return menuStyle; }
    public static boolean isChestMenuStyle() { return MENU_STYLE_CHEST.equalsIgnoreCase(menuStyle); }
    public static String normalizeMenuStyle(String v) { return MENU_STYLE_CHEST.equalsIgnoreCase(v) ? MENU_STYLE_CHEST : MENU_STYLE_CHAT; }

    public static String getFakePlayerPermission() { return fakePlayerPermission; }
    public static String normalizeFakePlayerPermission(String v) {
        String s = v == null ? "" : v.trim().toLowerCase();
        if (FAKE_PLAYER_OPS.equals(s) || FAKE_PLAYER_WHITELIST.equals(s)) {
            return s;
        }
        return FAKE_PLAYER_ALL;
    }

    /** 当前配置下，该玩家是否可以对 Carpet 假人执行传送/邀请操作。 */
    public static boolean isFakePlayerActionAllowed(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (FAKE_PLAYER_OPS.equals(fakePlayerPermission)) {
            return CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions());
        }
        if (FAKE_PLAYER_WHITELIST.equals(fakePlayerPermission)) {
            for (WhitelistEntry entry : fakePlayerWhitelist) {
                if (entry.uuid != null && entry.uuid.equalsIgnoreCase(player.getUUID().toString())) {
                    return true;
                }
                if (entry.name != null && entry.name.equalsIgnoreCase(player.getName().getString())) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    public static List<WhitelistEntry> getFakePlayerWhitelist() {
        return new ArrayList<>(fakePlayerWhitelist);
    }

    public static boolean addFakePlayerWhitelist(UUID uuid, String name) {
        for (WhitelistEntry entry : fakePlayerWhitelist) {
            if ((uuid != null && uuid.toString().equalsIgnoreCase(entry.uuid))
                    || (name != null && name.equalsIgnoreCase(entry.name))) {
                entry.uuid = uuid != null ? uuid.toString() : entry.uuid;
                entry.name = name != null ? name : entry.name;
                saveFakePlayerWhitelist();
                return false;
            }
        }
        fakePlayerWhitelist.add(new WhitelistEntry(uuid != null ? uuid.toString() : null, name));
        saveFakePlayerWhitelist();
        return true;
    }

    public static boolean removeFakePlayerWhitelist(String nameOrUuid) {
        if (nameOrUuid == null) {
            return false;
        }
        boolean removed = fakePlayerWhitelist.removeIf(entry ->
                (entry.uuid != null && entry.uuid.equalsIgnoreCase(nameOrUuid))
                        || (entry.name != null && entry.name.equalsIgnoreCase(nameOrUuid)));
        if (removed) {
            saveFakePlayerWhitelist();
        }
        return removed;
    }

    public static void loadFakePlayerWhitelist() {
        fakePlayerWhitelist.clear();
        Path path = getSaveDataDir().resolve(WHITELIST_FILE);
        if (!Files.exists(path)) {
            return;
        }
        try {
            String json = Files.readString(path);
            WhitelistEntry[] loaded = CONFIG_GSON.fromJson(json, WhitelistEntry[].class);
            if (loaded != null) {
                fakePlayerWhitelist.addAll(Arrays.asList(loaded));
                DebugLog.info("Loaded fake player whitelist from {}", path);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to load fake player whitelist: {}", e.getMessage());
        }
    }

    public static void saveFakePlayerWhitelist() {
        try {
            Path path = getSaveDataDir().resolve(WHITELIST_FILE);
            Files.writeString(path, CONFIG_GSON.toJson(fakePlayerWhitelist));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to save fake player whitelist: {}", e.getMessage());
        }
    }

    // ==================== Setters ====================
    public static void setWaitSeconds(int v) { waitSeconds = v; saveConfigValues(); }
    public static void setDebugMode(boolean v) { debugMode = v; saveConfigValues(); }
    public static void setMaxHomes(int v) { maxHomes = v; saveConfigValues(); }
    public static void setHomeInviteCooldown(int v) { homeInviteCooldown = v; saveConfigValues(); }
    public static void setHomeInviteTimeout(int v) { homeInviteTimeout = v; saveConfigValues(); }
    public static void setAllowTeleportRideEntity(boolean v) { allowTeleportRideEntity = v; saveConfigValues(); }
    public static void setRtpScope(int v) { rtpScope = v; saveConfigValues(); }
    public static void setRtpCooldownTime(int v) { rtpCooldownTime = v; saveConfigValues(); }
    public static void setMaxWarpCount(int v) { maxWarpCount = v; saveConfigValues(); }
    public static void setCooldownTime(long v) { cooldownTime = v; saveConfigValues(); }
    public static void setDefaultLanguage(String v) { defaultLanguage = v; saveConfigValues(); }
    public static void setSafeTeleport(boolean v) { safeTeleport = v; saveConfigValues(); }
    public static void setTeleportNeedTime(boolean v) { teleportNeedTime = v; saveConfigValues(); }
    public static void setTeleportDelayTime(int v) { teleportDelayTime = v; saveConfigValues(); }
    public static void setMenuStyle(String v) { menuStyle = normalizeMenuStyle(v); saveConfigValues(); }
    public static void setFakePlayerPermission(String v) { fakePlayerPermission = normalizeFakePlayerPermission(v); saveConfigValues(); }

    // 服务器实例
    private static MinecraftServer server;

    public static void setServer(MinecraftServer server) {
        ModConfigs.server = server;
    }

    public static MinecraftServer getServer() {
        return server;
    }

    /** 旧版 tpatool* 文件名 → 新 tpatools* 文件名。 */
    private static final Map<String, String> LEGACY_FILE_NAMES = Map.of(
            "tpatool.json", "tpatools.json",
            "tpatool_homes.json", "tpatools_homes.json",
            "tpatool_warps.json", "tpatools_warps.json",
            "tpatool_graves.json", "tpatools_graves.json",
            "tpatool_back.json", "tpatools_back.json",
            "tpatool_rtp_cooldowns.json", "tpatools_rtp_cooldowns.json",
            "tpatool_toggles.json", "tpatools_toggles.json",
            "tpatool_locks.json", "tpatools_locks.json"
    );

    /** 把当前目录里的旧文件名迁移为新文件名（保留已有新文件，不做覆盖）。 */
    private static void migrateLegacyFileNames(Path dir) {
        for (Map.Entry<String, String> entry : LEGACY_FILE_NAMES.entrySet()) {
            Path oldPath = dir.resolve(entry.getKey());
            Path newPath = dir.resolve(entry.getValue());
            if (!Files.exists(oldPath)) {
                continue;
            }
            if (Files.exists(newPath)) {
                LOGGER.warn("TPATools: 同时存在旧文件 {} 与新文件 {}，沿用新文件", oldPath, newPath);
                continue;
            }
            try {
                Files.move(oldPath, newPath);
                LOGGER.info("TPATools: 已将 {} 重命名为 {}", oldPath, newPath);
            } catch (IOException e) {
                LOGGER.error("Failed to rename legacy file {}: {}", oldPath, e.getMessage());
            }
        }
    }

    /** 全局配置目录（专用服务器，以及服务器尚未启动时的兜底）。 */
    public static Path getGlobalConfigDir() {
        Path configDir = FabricLoader.getInstance().getConfigDir().resolve("tpatools");
        try {
            if (!Files.exists(configDir)) {
                Files.createDirectories(configDir);
                DebugLog.info("Created config directory: {}", configDir.toString());
            }
            migrateLegacyFileNames(configDir);
        } catch (IOException e) {
            DebugLog.error("Failed to create config directory: {}", e.getMessage());
        }
        return configDir;
    }

    /**
     * 当前生效的配置目录。
     * <p>单人 / 局域网（集成服务器）：{@code <游戏目录>/saves/<存档名>/configs/tpatools/}；</p>
     * <p>专用服务器：{@code <config>/tpatools/}。</p>
     */
    public static Path getConfigDir() {
        MinecraftServer server = getServer();
        if (server != null && !server.isDedicatedServer()) {
            try {
                Path configDir = server.getWorldPath(LevelResource.ROOT).resolve("configs").resolve("tpatools");
                if (!Files.exists(configDir)) {
                    Files.createDirectories(configDir);
                    DebugLog.info("Created per-save config directory: {}", configDir);
                    migratePerSaveDir(server, configDir);
                }
                migrateLegacyFileNames(configDir);
                return configDir;
            } catch (IOException | RuntimeException e) {
                LOGGER.error("Failed to create per-save config directory: {}", e.getMessage());
            }
        }
        return getGlobalConfigDir();
    }

    /**
     * 存档级数据目录：单人/局域网与配置同目录（{@code <存档>/configs/tpatools/}），
     * 专用服务器沿用 {@code <config>/tpatools/}。
     */
    public static Path getSaveDataDir() {
        return getConfigDir();
    }

    /**
     * 首次为某个存档创建目录时做一次平滑迁移：
     * 1) 把旧版单机目录 {@code <存档>/tpatools/} 里的文件搬到新目录（同一存档，不会串存档）；
     * 2) 新存档还没有 config.json / tpatool.json 时，从旧版全局配置目录复制。
     */
    private static void migratePerSaveDir(MinecraftServer server, Path newDir) {
        try {
            Path oldWorldDir = server.getWorldPath(LevelResource.ROOT).resolve("tpatools");
            if (Files.isDirectory(oldWorldDir)) {
                try (var stream = Files.list(oldWorldDir)) {
                    stream.filter(Files::isRegularFile).forEach(old -> {
                        Path target = newDir.resolve(old.getFileName());
                        if (!Files.exists(target)) {
                            try {
                                Files.copy(old, target);
                            } catch (IOException e) {
                                LOGGER.error("Failed to migrate {}: {}", old, e.getMessage());
                            }
                        }
                    });
                }
                LOGGER.info("TPATools: 已将旧版单机数据从 {} 迁移到 {}", oldWorldDir, newDir);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Failed to migrate old per-save dir: {}", e.getMessage());
        }

        Path globalDir = getGlobalConfigDir();
        copyGlobalIfMissing(globalDir, newDir, "config.json", "config.json");
        copyGlobalIfMissing(globalDir, newDir, "tpatools.json", "tpatools.json");
        copyGlobalIfMissing(globalDir, newDir, "tpatool.json", "tpatools.json");

        logLegacyGlobalData(newDir);
    }

    private static void copyGlobalIfMissing(Path globalDir, Path newDir, String sourceName, String targetName) {
        Path src = globalDir.resolve(sourceName);
        Path dst = newDir.resolve(targetName);
        if (Files.exists(src) && !Files.exists(dst)) {
            try {
                Files.copy(src, dst);
                LOGGER.info("TPATools: 已从全局配置目录复制 {} 到 {}", sourceName, dst);
            } catch (IOException e) {
                LOGGER.error("Failed to copy {}: {}", sourceName, e.getMessage());
            }
        }
    }

    private static boolean legacyDataNoticeLogged = false;

    /** 从更早的「全服一份」版本升级上来时提示旧数据位置。 */
    private static void logLegacyGlobalData(Path saveDir) {
        if (legacyDataNoticeLogged) {
            return;
        }
        legacyDataNoticeLogged = true;
        Path legacyDir = getGlobalConfigDir();
        if (legacyDir.toAbsolutePath().normalize().equals(saveDir.toAbsolutePath().normalize())) {
            return;
        }
        String[] files = {
                "tpatools_homes.json", "tpatools_warps.json", "tpatools_graves.json",
                "tpatools_back.json", "tpatools_rtp_cooldowns.json",
                "tpatools_toggles.json", "tpatools_locks.json",
                "tpatool_homes.json", "tpatool_warps.json", "tpatool_graves.json",
                "tpatool_back.json", "tpatool_rtp_cooldowns.json",
                "tpatool_toggles.json", "tpatool_locks.json"
        };
        for (String file : files) {
            if (Files.exists(legacyDir.resolve(file))) {
                LOGGER.info("TPATools: 检测到旧版全局数据目录 {}（已不再用于单人存档）。如需保留旧数据，请手动复制到 {}",
                        legacyDir, saveDir);
                return;
            }
        }
    }

    /**
     * 判断某条命令当前是否需要 OP。
     *
     * <p>参数用 {@link PermissionSetSupplier} 而不是 {@code CommandSourceStack}：
     * 26.4 在给玩家发送命令树（{@code SuggestionBox.fillUsableCommands}）时会评估
     * {@code .requires(...)} 谓词，此时权限上下文里的 {@code COMMAND_SOURCE_STACK}
     * 可能是 {@code SuggestionContext}（例如 {@code ServerPlayer$3}），
     * 直接强转成 CommandSourceStack 会抛 ClassCastException 把玩家踢下线。
     * 两者都实现了 {@link PermissionSetSupplier}，用它取权限集合即可。</p>
     */
    public static boolean checkCommandPermission(PermissionSetSupplier source, String command) {
        boolean needOp = commandPermissions.getOrDefault(command, false);
        if (needOp) {
            return CommandPermissionLevels.LEVEL_GAMEMASTERS.check(source.permissions()); // 需要OP权限
        } else {
            return true; // 不需要OP权限
        }
    }


    /**
     * 生成 26.4 可接受的「动态 needop」命令谓词。
     *
     * <p>26.4 起 Brigadier 的 {@code .requires()} 只接受可识别的谓词：原版
     * {@link PermissionProviderCheck} 或 Fabric {@link PermissionPredicates} 生成的谓词。
     * 直接传普通 lambda 会在注册命令时抛 {@code UnsupportedOperationException}
     * （"Unsupported predicate ..."），客户端在加载世界时卡死。</p>
     *
     * <p>注意：{@code PermissionContext#get(COMMAND_SOURCE_STACK)} 的返回类型不是固定的——
     * 命令执行时通常是 {@code CommandSourceStack}，在构建命令树 / 补全时会变成
     * {@code SuggestionContext}，所以这里只按接口判断，不能强转。</p>
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Predicate<CommandSourceStack> permissionPredicate(String command) {
        return (Predicate<CommandSourceStack>) (Predicate) PermissionPredicates.custom(
                (PermissionContext context) -> {
                    if (!isCommandEnabled(command)) {
                        return false; // 命令已被 OP 关闭：所有人不可见/不可用
                    }
                    if (!commandPermissions.getOrDefault(command, false)) {
                        return true; // 不需要 OP：所有人可见/可用
                    }

                    // 需要 OP：优先按权限集合判断（命令执行路径），
                    // 拿不到权限集合时（给玩家发送命令树 / 计算补全时），退回按权限等级判断。
                    Object source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
                    if (source instanceof PermissionSetSupplier permissions) {
                        return checkCommandPermission(permissions, command);
                    }
                    PermissionLevel level = context.permissionLevel();
                    return level != null && level.isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
                },
                false);
    }

    /** 固定权限等级的谓词（同样必须用 PermissionProviderCheck 包装，不能传 lambda）。 */
    public static Predicate<CommandSourceStack> levelPredicate(PermissionCheck check) {
        return new PermissionProviderCheck<>(check);
    }

    // 命令权限状态
    public static final Map<String, Boolean> commandPermissions = new HashMap<>();

    // 命令开关（true = 可用）；由 OP 在 /tpatools configs enable 里设置，持久化到 config.json
    public static final Map<String, Boolean> commandEnabled = new HashMap<>();

    /** 可以开关的命令（快捷指令跟随所属分组，如 /homes、/delhome 跟随 home） */
    public static final List<String> TOGGLEABLE_COMMANDS = List.of("tpa", "home", "grave", "back", "rtp", "warp");

    public static boolean isCommandEnabled(String command) {
        return commandEnabled.getOrDefault(command, true);
    }

    public static void setCommandEnabled(String command, boolean enabled) {
        commandEnabled.put(command, enabled);
        saveConfigValues();
    }

    public static void initCommandEnabled() {
        for (String command : TOGGLEABLE_COMMANDS) {
            commandEnabled.putIfAbsent(command, true);
        }
    }

    // Tab补全提供器
    private static final SuggestionProvider<CommandSourceStack> COMMAND_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("tpa", "home", "grave", "back", "rtp", "warp");

    private static final SuggestionProvider<CommandSourceStack> BOOLEAN_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("true", "false");

    private static final SuggestionProvider<CommandSourceStack> LANGUAGE_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("en_us", "zh_cn", "fr_fr", "pt_br", "es_es", "zh_cn_cute");

    private static final SuggestionProvider<CommandSourceStack> RTP_SCOPE_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("10000", "20000", "50000", "100000");

    private static final SuggestionProvider<CommandSourceStack> TIME_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("3", "5", "10", "30", "60", "120", "300");

    private static final SuggestionProvider<CommandSourceStack> MAX_WARP_COUNT_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("1", "2", "3", "4", "5");

    private static final SuggestionProvider<CommandSourceStack> MENU_STYLE_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("chat", "chest");

    private static final SuggestionProvider<CommandSourceStack> FAKE_PLAYER_PERMISSION_SUGGESTIONS =
            SuggestLiteralString.suggestLiteral("all", "ops", "whitelist");

    private static final SuggestionProvider<CommandSourceStack> WHITELIST_SUGGESTIONS =
            SuggestionHelper.forPlayer((server, player, builder) -> {
                String remaining = builder.getRemaining().toLowerCase();
                for (WhitelistEntry entry : getFakePlayerWhitelist()) {
                    if (entry.name != null && entry.name.toLowerCase().startsWith(remaining)) {
                        builder.suggest(entry.name);
                    }
                }
                return builder.buildFuture();
            });

    // ==================== 配置持久化 ====================
    private static Path getConfigFile() {
        return getConfigDir().resolve("config.json");
    }

    public static void loadConfigValues() {
        Path configFile = getConfigFile();
        initCommandEnabled();
        if (!Files.exists(configFile)) {
            DebugLog.info("Config file not found, using defaults");
            return;
        }
        try (Reader reader = Files.newBufferedReader(configFile)) {
            ConfigData data = CONFIG_GSON.fromJson(reader, ConfigData.class);
            if (data == null) return;
            if (data.waitSeconds != null) waitSeconds = data.waitSeconds;
            if (data.debugMode != null) debugMode = data.debugMode;
            if (data.maxHomes != null) maxHomes = data.maxHomes;
            if (data.homeInviteCooldown != null) homeInviteCooldown = data.homeInviteCooldown;
            if (data.homeInviteTimeout != null) homeInviteTimeout = data.homeInviteTimeout;
            if (data.allowTeleportRideEntity != null) allowTeleportRideEntity = data.allowTeleportRideEntity;
            if (data.databaseType != null) databaseType = data.databaseType;
            if (data.mysqlHost != null) mysqlHost = data.mysqlHost;
            if (data.mysqlPort != null) mysqlPort = data.mysqlPort;
            if (data.mysqlDatabase != null) mysqlDatabase = data.mysqlDatabase;
            if (data.mysqlUsername != null) mysqlUsername = data.mysqlUsername;
            if (data.mysqlPassword != null) mysqlPassword = data.mysqlPassword;
            if (data.rtpScope != null) rtpScope = data.rtpScope;
            if (data.rtpCooldownTime != null) rtpCooldownTime = data.rtpCooldownTime;
            if (data.rtpMaxAttempts != null) rtpMaxAttempts = data.rtpMaxAttempts;
            if (data.rtpMinY != null) rtpMinY = data.rtpMinY;
            if (data.rtpMaxY != null) rtpMaxY = data.rtpMaxY;
            if (data.maxWarpCount != null) maxWarpCount = data.maxWarpCount;
            if (data.cooldownTime != null) cooldownTime = data.cooldownTime;
            if (data.safeTeleport != null) safeTeleport = data.safeTeleport;
            if (data.defaultLanguage != null) defaultLanguage = data.defaultLanguage;
            if (data.teleportNeedTime != null) teleportNeedTime = data.teleportNeedTime;
            if (data.teleportDelaySeconds != null) teleportDelayTime = data.teleportDelaySeconds;
            if (data.menuStyle != null) menuStyle = normalizeMenuStyle(data.menuStyle);
            if (data.fakePlayerPermission != null) fakePlayerPermission = normalizeFakePlayerPermission(data.fakePlayerPermission);
            if (data.commandEnabled != null) {
                commandEnabled.clear();
                commandEnabled.putAll(data.commandEnabled);
            }
            initCommandEnabled();
            DebugLog.info("Config loaded from {}", configFile);
        } catch (Exception e) {
            LOGGER.error("Failed to load config: {}", e.getMessage());
        }
    }

    public static void saveConfigValues() {
        ConfigData data = new ConfigData();
        data.waitSeconds = waitSeconds;
        data.debugMode = debugMode;
        data.maxHomes = maxHomes;
        data.homeInviteCooldown = homeInviteCooldown;
        data.homeInviteTimeout = homeInviteTimeout;
        data.allowTeleportRideEntity = allowTeleportRideEntity;
        data.databaseType = databaseType;
        data.mysqlHost = mysqlHost;
        data.mysqlPort = mysqlPort;
        data.mysqlDatabase = mysqlDatabase;
        data.mysqlUsername = mysqlUsername;
        data.mysqlPassword = mysqlPassword;
        data.rtpScope = rtpScope;
        data.rtpCooldownTime = rtpCooldownTime;
        data.rtpMaxAttempts = rtpMaxAttempts;
        data.rtpMinY = rtpMinY;
        data.rtpMaxY = rtpMaxY;
        data.maxWarpCount = maxWarpCount;
        data.cooldownTime = cooldownTime;
        data.safeTeleport = safeTeleport;
        data.defaultLanguage = defaultLanguage;
        data.teleportNeedTime = teleportNeedTime;
        data.teleportDelaySeconds = teleportDelayTime;
        data.menuStyle = menuStyle;
        data.fakePlayerPermission = fakePlayerPermission;
        data.commandEnabled = new HashMap<>(commandEnabled);

        try (Writer writer = Files.newBufferedWriter(getConfigFile())) {
            CONFIG_GSON.toJson(data, writer);
        } catch (Exception e) {
            LOGGER.error("Failed to save config: {}", e.getMessage());
        }
    }

    private static class ConfigData {
        Integer waitSeconds;
        Boolean debugMode;
        Integer maxHomes;
        Integer homeInviteCooldown;
        Integer homeInviteTimeout;
        Boolean allowTeleportRideEntity;
        String databaseType;
        String mysqlHost;
        Integer mysqlPort;
        String mysqlDatabase;
        String mysqlUsername;
        String mysqlPassword;
        Integer rtpScope;
        Integer rtpCooldownTime;
        Integer rtpMaxAttempts;
        Integer rtpMinY;
        Integer rtpMaxY;
        Integer maxWarpCount;
        Long cooldownTime;
        Boolean safeTeleport;
        String defaultLanguage;
        Boolean teleportNeedTime;
        Integer teleportDelaySeconds;
        @SerializedName("menustyle")
        String menuStyle;
        @SerializedName("fakeplayerpermission")
        String fakePlayerPermission;
        Map<String, Boolean> commandEnabled;
    }

    public static class DebugLog {
        public static void info(String message, Object... args) {
            if (isDebugEnabled()) {
                LOGGER.info("[DEBUG INFO] " + message, args);
            }
        }

        public static void warn(String message, Object... args) {
            if (isDebugEnabled()) {
                LOGGER.warn("[DEBUG WARN] " + message, args);
            }
        }

        public static void error(String message, Object... args) {
            if (isDebugEnabled()) {
                LOGGER.error("[DEBUG ERROR] " + message, args);
            }
        }

        public static void log(String message, Object... args) {
            info(message, args);
        }

    }

    private static void listFakePlayerWhitelist(CommandSourceStack source) {
        List<WhitelistEntry> entries = getFakePlayerWhitelist();
        if (entries.isEmpty()) {
            source.sendSuccess(() -> ModUtils.translateWithFallback(
                    "command.tpatools.config.fakeplayerwhitelist.list_empty",
                    "The fake player whitelist is empty."), false);
            return;
        }
        StringBuilder names = new StringBuilder();
        for (WhitelistEntry entry : entries) {
            if (!names.isEmpty()) {
                names.append(", ");
            }
            names.append(entry.name != null ? entry.name : String.valueOf(entry.uuid));
        }
        source.sendSuccess(() -> ModUtils.translateWithFallback(
                "command.tpatools.config.fakeplayerwhitelist.list_header",
                "Fake player whitelist (%s): %s", entries.size(), names.toString()), false);
    }

    //初始化命令权限
    public static void initCommandPermissions() {
        commandPermissions.putIfAbsent("tpa", false);
        commandPermissions.putIfAbsent("home", false);
        commandPermissions.putIfAbsent("grave", false);
        commandPermissions.putIfAbsent("back", false);
        commandPermissions.putIfAbsent("rtp", false);
        commandPermissions.putIfAbsent("warp", false);
        commandPermissions.putIfAbsent("debug", false);
    }

    //注册tpatool管理命令
    public static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext buildContext) {
        dispatcher.register(
                Commands.literal("tpatools")
                        .executes(context -> {  // 无参数时显示设置菜单（按 menustyle 决定聊天/箱子）
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            ModChatMenus.ConfigMenus.showSettingsMenu(player);
                            return 1;
                        })
                        .then(Commands.literal("configs")
                                .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.ConfigMenus.showConfigsMenu(player);
                                    return 1;
                                })
                                .then(Commands.literal("setlanguage")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showSetLanguageMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("lang", StringArgument.string())
                                                .suggests(LANGUAGE_SUGGESTIONS)
                                                .executes(context -> {
                                                    String lang = StringArgument.getString(context, "lang");
                                                    if (lang.equals("en_us") || lang.equals("zh_cn") || lang.equals("fr_fr") || lang.equals("pt_br") || lang.equals("es_es") || lang.equals("zh_cn_cute")) {
                                                        setDefaultLanguage(lang);
                                                        ModUtils.loadTranslations(lang);
                                                        context.getSource().sendSuccess(
                                                                () -> ModUtils.translateWithFallback("command.tpatools.setlanguage.success", "Language set to %s.", lang),
                                                                true
                                                        );
                                                        DebugLog.info("Language switched to {} by {}", lang, context.getSource().getDisplayName().getString());
                                                        return 1;
                                                    }
                                                    context.getSource().sendFailure(
                                                            ModUtils.translateWithFallback("command.tpatools.setlanguage.invalid", "Invalid language.")
                                                    );
                                                    return 0;
                                                })))
                                .then(Commands.literal("setmaxhome")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showSetMaxHomeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("count", IntegerArgument.integer(1))
                                                .executes(context -> {
                                                    int count = IntegerArgument.getInteger(context, "count");
                                                    setMaxHomes(count);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback("command.tpatools.setmaxhome.success", "Maximum homes set to %s.", count),
                                                            true
                                                    );
                                                    DebugLog.info("Max homes set to {} by {}", count, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("needop")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showNeedOpMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("command", StringArgument.string())
                                                .suggests(COMMAND_SUGGESTIONS)
                                                .then(Commands.argument("enable", StringArgument.string())
                                                        .suggests(BOOLEAN_SUGGESTIONS)
                                                        .executes(context -> {
                                                            String command = StringArgument.getString(context, "command");
                                                            String enableStr = StringArgument.getString(context, "enable");
                                                            boolean enable = enableStr.equalsIgnoreCase("true");
                                                            if (!Arrays.asList("tpa", "home", "grave", "back", "warp", "rtp").contains(command)) {
                                                                context.getSource().sendFailure(
                                                                        ModUtils.translateWithFallback("command.tpatools.needop.invalid_command", "Invalid command. Use 'tpa', 'home', 'grave', 'back', 'warp', or 'rtp'.")
                                                                );
                                                                return 0;
                                                            }
                                                            commandPermissions.put(command, enable);
                                                            TPAHandler.saveCommandPermissions();
                                                            context.getSource().sendSuccess(
                                                                    () -> ModUtils.translateWithFallback(
                                                                            enable ? "command.tpatools.needop.success_enabled" : "command.tpatools.needop.success_disabled",
                                                                            enable ? "%s commands now require OP permission." : "%s commands now do not require OP permission.",
                                                                            command
                                                                    ),
                                                                    true
                                                            );
                                                            DebugLog.info("{} commands set to {} OP by {}", command, enable ? "require" : "not require", context.getSource().getDisplayName().getString());
                                                            return 1;
                                                        }))))
                                .then(Commands.literal("menustyle")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showMenuStyleMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("style", StringArgument.string())
                                                .suggests(MENU_STYLE_SUGGESTIONS)
                                                .executes(context -> {
                                                    String style = StringArgument.getString(context, "style").toLowerCase();
                                                    if (!style.equals(MENU_STYLE_CHAT) && !style.equals(MENU_STYLE_CHEST)) {
                                                        context.getSource().sendFailure(ModUtils.translateWithFallback(
                                                                "command.tpatools.config.menustyle.invalid",
                                                                "Invalid menu style. Use 'chat' or 'chest'."));
                                                        return 0;
                                                    }
                                                    setMenuStyle(style);
                                                    context.getSource().sendSuccess(() -> ModUtils.translateWithFallback(
                                                            "command.tpatools.config.menustyle.success",
                                                            "Menu style set to %s.", style), true);
                                                    DebugLog.info("Menu style set to {} by {}", style,
                                                            context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("fakeplayerpermission")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showFakePlayerPermissionMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("mode", StringArgument.string())
                                                .suggests(FAKE_PLAYER_PERMISSION_SUGGESTIONS)
                                                .executes(context -> {
                                                    String mode = StringArgument.getString(context, "mode").toLowerCase();
                                                    if (!mode.equals(FAKE_PLAYER_ALL) && !mode.equals(FAKE_PLAYER_OPS) && !mode.equals(FAKE_PLAYER_WHITELIST)) {
                                                        context.getSource().sendFailure(ModUtils.translateWithFallback(
                                                                "command.tpatools.config.fakeplayerpermission.invalid",
                                                                "Invalid permission mode. Use all, ops or whitelist."));
                                                        return 0;
                                                    }
                                                    setFakePlayerPermission(mode);
                                                    context.getSource().sendSuccess(() -> ModUtils.translateWithFallback(
                                                            "command.tpatools.config.fakeplayerpermission.success",
                                                            "Fake player permission set to %s.", mode), true);
                                                    return 1;
                                                })))
                                .then(Commands.literal("fakeplayerwhitelist")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showFakePlayerWhitelistMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.literal("list")
                                                .executes(context -> {
                                                    listFakePlayerWhitelist(context.getSource());
                                                    return 1;
                                                }))
                                        .then(Commands.literal("add")
                                                .then(Commands.argument("player", EntityArgument.player())
                                                        .executes(context -> {
                                                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                                            boolean added = addFakePlayerWhitelist(target.getUUID(), target.getName().getString());
                                                            context.getSource().sendSuccess(() -> ModUtils.translateWithFallback(
                                                                    added ? "command.tpatools.config.fakeplayerwhitelist.added"
                                                                            : "command.tpatools.config.fakeplayerwhitelist.already",
                                                                    added ? "Added %s to the fake player whitelist."
                                                                            : "%s is already in the fake player whitelist.",
                                                                    target.getName().getString()), true);
                                                            return 1;
                                                        })))
                                        .then(Commands.literal("remove")
                                                .then(Commands.argument("player", StringArgument.string())
                                                        .suggests(WHITELIST_SUGGESTIONS)
                                                        .executes(context -> {
                                                            String name = StringArgument.getString(context, "player").trim();
                                                            boolean removed = removeFakePlayerWhitelist(name);
                                                            if (removed) {
                                                                context.getSource().sendSuccess(() -> ModUtils.translateWithFallback(
                                                                        "command.tpatools.config.fakeplayerwhitelist.removed",
                                                                        "Removed %s from the fake player whitelist.", name), true);
                                                                return 1;
                                                            }
                                                            context.getSource().sendFailure(ModUtils.translateWithFallback(
                                                                    "command.tpatools.config.fakeplayerwhitelist.not_found",
                                                                    "%s is not in the fake player whitelist.", name));
                                                            return 0;
                                                        }))))
                                .then(Commands.literal("enable")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showEnableCommandsMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("command", StringArgument.string())
                                                .suggests(COMMAND_SUGGESTIONS)
                                                .then(Commands.argument("enable", StringArgument.string())
                                                        .suggests(BOOLEAN_SUGGESTIONS)
                                                        .executes(context -> {
                                                            String command = StringArgument.getString(context, "command");
                                                            String enableStr = StringArgument.getString(context, "enable");
                                                            boolean enable = enableStr.equalsIgnoreCase("true");
                                                            if (!TOGGLEABLE_COMMANDS.contains(command)) {
                                                                context.getSource().sendFailure(
                                                                        ModUtils.translateWithFallback(
                                                                                "command.tpatools.enable.invalid_command",
                                                                                "Invalid command. Use 'tpa', 'home', 'grave', 'back', 'warp', or 'rtp'."
                                                                        )
                                                                );
                                                                return 0;
                                                            }
                                                            setCommandEnabled(command, enable);
                                                            context.getSource().sendSuccess(
                                                                    () -> ModUtils.translateWithFallback(
                                                                            enable ? "command.tpatools.enable.success_enabled" : "command.tpatools.enable.success_disabled",
                                                                            enable ? "%s commands are now enabled." : "%s commands are now disabled.",
                                                                            command
                                                                    ),
                                                                    true
                                                            );
                                                            DebugLog.info("{} commands set to {} by {}", command, enable ? "enabled" : "disabled", context.getSource().getDisplayName().getString());
                                                            return 1;
                                                        }))))
                                .then(Commands.literal("tpacdtime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showTPACDTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(0))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setCooldownTime(time * 1000L);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.tpacdtime.success",
                                                                    "TPA cooldown time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("TPA cooldown time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("tpawaittime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showTPAWaitTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(0))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setWaitSeconds(time);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.tpawaittime.success",
                                                                    "TPA wait time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("TPA wait time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                                                                }))
                                                                                )
                                .then(Commands.literal("homeinviteovertime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showHomeInviteOverTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(1))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setHomeInviteTimeout(time);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.home.inviteovertime.success",
                                                                    "Home invite timeout time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Home invite timeout time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("homeinvitecdtime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showHomeInviteCDTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(0))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setHomeInviteCooldown(time);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.home.invitecdtime.success",
                                                                    "Home invite cooldown time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Home invite cooldown time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("allowteleportrideentity")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showAllowTeleportRideEntityMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("enable", StringArgument.string())
                                                .suggests(BOOLEAN_SUGGESTIONS)
                                                .executes(context -> {
                                                    String enableStr = StringArgument.getString(context, "enable");
                                                    boolean enable = enableStr.equalsIgnoreCase("true");
                                                    setAllowTeleportRideEntity(enable);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    enable ? "command.tpatools.config.allowteleportrideentity.enabled" : "command.tpatools.config.allowteleportrideentity.disabled",
                                                                    enable ? "Ride entity teleport enabled." : "Ride entity teleport disabled."
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Ride entity teleport {} by {}", enable ? "enabled" : "disabled", context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("safeteleport")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showSafeTeleportMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("enable", StringArgument.string())
                                                .suggests(BOOLEAN_SUGGESTIONS)
                                                .executes(context -> {
                                                    String enableStr = StringArgument.getString(context, "enable");
                                                    boolean enable = enableStr.equalsIgnoreCase("true");
                                                    setSafeTeleport(enable);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    enable ? "command.tpatools.config.safeteleport.enabled" : "command.tpatools.config.safeteleport.disabled",
                                                                    enable ? "Safe teleport enabled." : "Safe teleport disabled."
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Safe teleport {} by {}", enable ? "enabled" : "disabled", context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("rtpcdtime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showRTPCooldownTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(0))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setRtpCooldownTime(time);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.config.rtp.cooldown.success",
                                                                    "RTP cooldown time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("RTP cooldown time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("teleportneedtime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showTeleportNeedTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("enable", StringArgument.string())
                                                .suggests(BOOLEAN_SUGGESTIONS)
                                                .executes(context -> {
                                                    String enableStr = StringArgument.getString(context, "enable");
                                                    boolean enable = enableStr.equalsIgnoreCase("true");
                                                    setTeleportNeedTime(enable);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    enable ? "command.tpatools.config.teleportneedtime.enabled" : "command.tpatools.config.teleportneedtime.disabled",
                                                                    enable ? "Teleport delay enabled. Players must stand still before teleporting." : "Teleport delay disabled. Players will teleport immediately."
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Teleport delay {} by {}", enable ? "enabled" : "disabled", context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("teleportdelaytime")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showTeleportDelayTimeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("time", IntegerArgument.integer(1))
                                                .suggests(TIME_SUGGESTIONS)
                                                .executes(context -> {
                                                    int time = IntegerArgument.getInteger(context, "time");
                                                    setTeleportDelayTime(time);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.config.teleportdelaytime.success",
                                                                    "Teleport delay time set to %d seconds.",
                                                                    time
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Teleport delay time set to {} seconds by {}",
                                                            time, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("rtpscope")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showRTPScopeMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("scope", IntegerArgument.integer(0))
                                                .suggests(RTP_SCOPE_SUGGESTIONS)
                                                .executes(context -> {
                                                    int scope = IntegerArgument.getInteger(context, "scope");
                                                    setRtpScope(scope);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.config.rtp.scope.success",
                                                                    "RTP scope set to %d blocks.",
                                                                    scope
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("RTP scope set to {} blocks by {}",
                                                            scope, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                                .then(Commands.literal("setmaxwarpcount")
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            ModChatMenus.ConfigMenus.showMaxWarpCountMenu(player);
                                            return 1;
                                        })
                                        .then(Commands.argument("count", IntegerArgument.integer(0))
                                                .suggests(MAX_WARP_COUNT_SUGGESTIONS)
                                                .executes(context -> {
                                                    int count = IntegerArgument.getInteger(context, "count");
                                                    setMaxWarpCount(count);
                                                    context.getSource().sendSuccess(
                                                            () -> ModUtils.translateWithFallback(
                                                                    "command.tpatools.config.maxwarpcount.success",
                                                                    "Max warp count set to %d.",
                                                                    count
                                                            ),
                                                            true
                                                    );
                                                    DebugLog.info("Max warp count set to {} by {}",
                                                            count, context.getSource().getDisplayName().getString());
                                                    return 1;
                                                })))
                        )
                        .then(Commands.literal("debug")
                                .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.ConfigMenus.showDebugMenu(player);
                                    return 1;
                                })
                                .then(Commands.argument("enable", StringArgument.string())
                                    .suggests(BOOLEAN_SUGGESTIONS)
                                    .executes(context -> {
                                        String enableStr = StringArgument.getString(context, "enable");
                                        boolean enable = enableStr.equalsIgnoreCase("true");
                                        setDebugMode(enable);
                                        context.getSource().sendSuccess(
                                            () -> ModUtils.translateWithFallback(
                                                    enable ? "command.tpatools.debug.enabled" : "command.tpatools.debug.disabled",
                                                    enable ? "Debug mode enabled." : "Debug mode disabled."
                                            ),
                                            true
                                        );
                                        DebugLog.info("Debug mode {} by {}", enable ? "enabled" : "disabled", context.getSource().getDisplayName().getString());
                                        return 1;
                                    })))
                        .then(Commands.literal("about")
                                .requires(ModConfigs.levelPredicate(CommandPermissionLevels.LEVEL_ALL))
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    ModChatMenus.ConfigMenus.showAboutMenu(player);
                                    return 1;
                                })
                        )
        );
    }
}
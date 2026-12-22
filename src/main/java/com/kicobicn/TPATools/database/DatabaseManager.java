package com.kicobicn.TPATools.database;

import com.kicobicn.TPATools.config.ModConfigs;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

public class DatabaseManager {
    private static final Logger LOGGER = LogManager.getLogger("TPAtools");

    /**
     * 服务器生命周期内共享的唯一连接。
     * 注意：任何调用方都不能关闭这个连接（不要用 try-with-resources 包住它），
     * 只允许关闭它创建的 Statement / ResultSet。
     */
    private static Connection connection;

    /** 实际生效的存储后端：mysql / json */
    private static String databaseType = "json";

    // MySQL 配置
    private static String host = "localhost";
    private static int port = 3306;
    private static String database = "tpatools";
    private static String username = "root";
    private static String password = "";

    // ==================== 初始化 ====================
    public static void initialize() {
        databaseType = normalize(ModConfigs.getDatabaseType());

        if (!isMysqlEnabled()) {
            connection = null;
            ModConfigs.DebugLog.info("Database backend: json");
            return;
        }

        host = ModConfigs.getMysqlHost();
        port = ModConfigs.getMysqlPort();
        database = ModConfigs.getMysqlDatabase();
        username = ModConfigs.getMysqlUsername();
        password = ModConfigs.getMysqlPassword();

        try {
            // 用反射加载驱动，避免 JSON 模式下对 MySQL 驱动产生硬链接
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            LOGGER.error("MySQL driver not found on classpath, fallback to json backend: {}", e.getMessage());
            databaseType = "json";
            connection = null;
            return;
        }

        try {
            connection = openConnection();
            createTables();
            ModConfigs.DebugLog.info("MySQL connection established: {}:{}/{}", host, port, database);
        } catch (SQLException e) {
            LOGGER.error("Failed to connect to MySQL ({}:{}/{}): {}, fallback to json backend",
                    host, port, database, e.getMessage());
            databaseType = "json";
            connection = null;
        }
    }

    private static Connection openConnection() throws SQLException {
        String url = String.format(
                "jdbc:mysql://%s:%d/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&useUnicode=true&characterEncoding=utf8",
                host, port, database);
        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password);
        return DriverManager.getConnection(url, props);
    }

    // ==================== 建表 ====================
    private static void createTables() throws SQLException {
        String[] ddl = new String[]{
                // 命令权限表
                """
                CREATE TABLE IF NOT EXISTS command_permissions (
                    command VARCHAR(50) PRIMARY KEY,
                    need_op BOOLEAN NOT NULL
                )
                """,
                // 免打扰状态表
                """
                CREATE TABLE IF NOT EXISTS toggle_states (
                    player_uuid VARCHAR(36) PRIMARY KEY,
                    enabled BOOLEAN NOT NULL,
                    player_name VARCHAR(50)
                )
                """,
                // 锁定玩家表
                """
                CREATE TABLE IF NOT EXISTS locked_players (
                    player_uuid VARCHAR(36) NOT NULL,
                    locked_uuid VARCHAR(36) NOT NULL,
                    player_name VARCHAR(50),
                    locked_name VARCHAR(50),
                    PRIMARY KEY (player_uuid, locked_uuid)
                )
                """,
                // 玩家家园表
                """
                CREATE TABLE IF NOT EXISTS player_homes (
                    player_uuid VARCHAR(36) NOT NULL,
                    home_name VARCHAR(50) NOT NULL,
                    dimension VARCHAR(100) NOT NULL,
                    x DOUBLE NOT NULL,
                    y DOUBLE NOT NULL,
                    z DOUBLE NOT NULL,
                    x_rot FLOAT NOT NULL,
                    y_rot FLOAT NOT NULL,
                    owner_name VARCHAR(50),
                    PRIMARY KEY (player_uuid, home_name)
                )
                """,
                // 家园分享表
                """
                CREATE TABLE IF NOT EXISTS home_shares (
                    player_uuid VARCHAR(36) NOT NULL,
                    home_name VARCHAR(50) NOT NULL,
                    shared_with VARCHAR(36) NOT NULL,
                    shared_name VARCHAR(50),
                    PRIMARY KEY (player_uuid, home_name, shared_with),
                    FOREIGN KEY (player_uuid, home_name) REFERENCES player_homes(player_uuid, home_name)
                )
                """,
                // 公开家园表
                """
                CREATE TABLE IF NOT EXISTS public_homes (
                    player_uuid VARCHAR(36) NOT NULL,
                    player_name VARCHAR(50) NOT NULL,
                    home_name VARCHAR(50) NOT NULL,
                    PRIMARY KEY (player_uuid, home_name),
                    FOREIGN KEY (player_uuid, home_name) REFERENCES player_homes(player_uuid, home_name)
                )
                """,
                // 死亡位置表
                """
                CREATE TABLE IF NOT EXISTS player_graves (
                    player_uuid VARCHAR(36) PRIMARY KEY,
                    player_name VARCHAR(50),
                    dimension VARCHAR(100) NOT NULL,
                    x DOUBLE NOT NULL,
                    y DOUBLE NOT NULL,
                    z DOUBLE NOT NULL,
                    x_rot FLOAT NOT NULL,
                    y_rot FLOAT NOT NULL
                )
                """,
                // 地标点表（此前缺失，导致 MySQL 模式下 /warp 读写全部失败）
                """
                CREATE TABLE IF NOT EXISTS warp_points (
                    name VARCHAR(50) PRIMARY KEY,
                    dimension VARCHAR(100) NOT NULL,
                    x DOUBLE NOT NULL,
                    y DOUBLE NOT NULL,
                    z DOUBLE NOT NULL,
                    x_rot FLOAT NOT NULL,
                    y_rot FLOAT NOT NULL,
                    creator_uuid VARCHAR(36),
                    creator_name VARCHAR(50)
                )
                """,
                // /back 返回点表
                """
                CREATE TABLE IF NOT EXISTS player_back (
                    player_uuid VARCHAR(36) PRIMARY KEY,
                    player_name VARCHAR(50),
                    dimension VARCHAR(100) NOT NULL,
                    x DOUBLE NOT NULL,
                    y DOUBLE NOT NULL,
                    z DOUBLE NOT NULL,
                    x_rot FLOAT NOT NULL,
                    y_rot FLOAT NOT NULL
                )
                """,
                // RTP 冷却表
                """
                CREATE TABLE IF NOT EXISTS rtp_cooldowns (
                    player_uuid VARCHAR(36) PRIMARY KEY,
                    last_used BIGINT NOT NULL,
                    player_name VARCHAR(50)
                )
                """
        };

        try (Statement stmt = connection.createStatement()) {
            for (String sql : ddl) {
                stmt.execute(sql);
            }
        }
        // 旧数据库升级：尝试补充玩家名列（已存在时 MySQL 会报重复列，忽略即可）
        String[] alterColumns = {
                "ALTER TABLE toggle_states ADD COLUMN player_name VARCHAR(50)",
                "ALTER TABLE locked_players ADD COLUMN player_name VARCHAR(50)",
                "ALTER TABLE locked_players ADD COLUMN locked_name VARCHAR(50)",
                "ALTER TABLE player_homes ADD COLUMN owner_name VARCHAR(50)",
                "ALTER TABLE home_shares ADD COLUMN shared_name VARCHAR(50)",
                "ALTER TABLE player_graves ADD COLUMN player_name VARCHAR(50)",
                "ALTER TABLE warp_points ADD COLUMN creator_uuid VARCHAR(36)",
                "ALTER TABLE warp_points ADD COLUMN creator_name VARCHAR(50)",
                "ALTER TABLE player_back ADD COLUMN player_name VARCHAR(50)",
                "ALTER TABLE rtp_cooldowns ADD COLUMN player_name VARCHAR(50)"
        };
        for (String sql : alterColumns) {
            try (Statement stmt = connection.createStatement()) {
                stmt.execute(sql);
            } catch (SQLException ignored) {
                // 列已存在或旧数据库不支持重复添加
            }
        }
    }

    // ==================== 访问接口 ====================
    /**
     * 获取共享连接。MySQL 未启用、驱动缺失、连接断开且重连失败时返回 null，
     * 调用方必须做 null 判断并回退到 JSON 实现。
     */
    public static Connection getConnection() {
        if (!isMysqlEnabled()) {
            return null;
        }
        try {
            if (connection == null || connection.isClosed()) {
                connection = openConnection();
                createTables();
                ModConfigs.DebugLog.info("MySQL connection (re)established");
            }
            return connection;
        } catch (SQLException e) {
            LOGGER.error("Failed to (re)connect MySQL: {}, fallback to json backend", e.getMessage());
            databaseType = "json";
            connection = null;
            return null;
        }
    }

    /** 当前是否真的在使用 MySQL（连接可用） */
    public static boolean isUsingMySQL() {
        if (!isMysqlEnabled() || connection == null) {
            return false;
        }
        try {
            return !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /** 配置里是否选择了 mysql（不代表连接一定可用） */
    public static boolean isMysqlEnabled() {
        return "mysql".equals(databaseType);
    }

    private static String normalize(String type) {
        if (type == null) {
            return "json";
        }
        String trimmed = type.trim().toLowerCase();
        return trimmed.isEmpty() ? "json" : trimmed;
    }

    public static void close() {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
            ModConfigs.DebugLog.info("MySQL connection closed");
        } catch (SQLException e) {
            LOGGER.error("Failed to close MySQL connection: {}", e.getMessage());
        } finally {
            connection = null;
        }
    }
}

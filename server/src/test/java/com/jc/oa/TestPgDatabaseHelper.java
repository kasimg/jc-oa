package com.jc.oa;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * 集成测试临时 PG 库构建助手：
 * 1) 按 db/migration/*.sql 内容指纹缓存模板库 oa_test_tpl_<hash12>，仅首次/迁移变更时跑一次 Flyway；
 * 2) 全流程加 PG 咨询锁保护，多 fork 并行时串行秒克隆（~0.2s/fork），零并发冲突；
 * 3) 对临时测试库关闭 synchronous_commit（仅作用于测试库，不碰 dev/prod），大幅消除逐条测试写盘 fsync 等待。
 */
final class TestPgDatabaseHelper {

    private static final long TEMPLATE_LOCK_KEY = 78349201L;
    private static final String TEMPLATE_PREFIX = "oa_test_tpl_";
    private static final int MAX_CACHED_TEMPLATES = 2;

    private TestPgDatabaseHelper() {
    }

    /**
     * @return true 表示模板库克隆成功（库内已包含全量 Flyway 迁移，Spring Boot 可跳过重复校验）；
     *         false 表示降级为普通空库（需由 Spring Boot Flyway 补跑迁移）。
     */
    static boolean createTestDatabase(String host, String port, String user, String pass, String dbName) {
        String tplName = TEMPLATE_PREFIX + migrationFingerprint();
        try (Connection conn = open(host, port, "postgres", user, pass)) {
            exec(conn, "SELECT pg_advisory_lock(" + TEMPLATE_LOCK_KEY + ")");
            try {
                ensureTemplate(conn, host, port, user, pass, tplName);
                exec(conn, "CREATE DATABASE " + dbName + " TEMPLATE " + tplName + " OWNER " + user);
            } finally {
                exec(conn, "SELECT pg_advisory_unlock(" + TEMPLATE_LOCK_KEY + ")");
            }
            exec(conn, "ALTER DATABASE " + dbName + " SET synchronous_commit = off");
            return true;
        } catch (RuntimeException | SQLException e) {
            fallbackCreatePlain(host, port, user, pass, dbName, e);
            return false;
        }
    }

    static void dropTestDatabase(String host, String port, String user, String pass, String dbName) {
        try (Connection conn = open(host, port, "postgres", user, pass)) {
            exec(conn, "DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
        } catch (RuntimeException | SQLException e) {
            System.err.println("[OaIntegrationTest] 测试库清理失败 " + dbName + ": " + e.getMessage());
        }
    }

    private static void ensureTemplate(Connection adminConn, String host, String port,
            String user, String pass, String tplName) throws SQLException {
        if (databaseExists(adminConn, tplName)) {
            terminateConnections(adminConn, tplName);
            return;
        }
        exec(adminConn, "CREATE DATABASE " + tplName + " OWNER " + user);
        exec(adminConn, "ALTER DATABASE " + tplName + " SET synchronous_commit = off");
        String tplUrl = jdbcUrl(host, port, tplName);
        Flyway.configure()
                .dataSource(tplUrl, user, pass)
                .locations("classpath:db/migration")
                .outOfOrder(true)
                .load()
                .migrate();
        terminateConnections(adminConn, tplName);
        pruneOldTemplates(adminConn, tplName);
    }

    private static void fallbackCreatePlain(String host, String port, String user, String pass,
            String dbName, Exception cause) {
        System.err.println("[OaIntegrationTest] 模板库克隆降级为普通建库 (" + cause.getMessage() + ")");
        try (Connection conn = open(host, port, "postgres", user, pass)) {
            exec(conn, "CREATE DATABASE " + dbName + " OWNER " + user);
            exec(conn, "ALTER DATABASE " + dbName + " SET synchronous_commit = off");
        } catch (SQLException e) {
            throw new IllegalStateException("测试库建库失败: " + dbName, e);
        }
    }

    private static boolean databaseExists(Connection conn, String dbName) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static void terminateConnections(Connection conn, String dbName) throws SQLException {
        String sql = "SELECT pg_terminate_backend(pid) FROM pg_stat_activity "
                + "WHERE datname = ? AND pid <> pg_backend_pid()";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dbName);
            ps.execute();
        }
    }

    private static void pruneOldTemplates(Connection conn, String keepName) {
        String sql = "SELECT datname FROM pg_database "
                + "WHERE datname LIKE ? AND datname <> ? AND pg_get_userbyid(datdba) = current_user "
                + "ORDER BY oid DESC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, TEMPLATE_PREFIX + "%");
            ps.setString(2, keepName);
            List<String> stale = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                int kept = 1;
                while (rs.next()) {
                    if (++kept > MAX_CACHED_TEMPLATES) {
                        stale.add(rs.getString(1));
                    }
                }
            }
            for (String old : stale) {
                exec(conn, "DROP DATABASE IF EXISTS " + old + " WITH (FORCE)");
            }
        } catch (SQLException e) {
            System.err.println("[OaIntegrationTest] 清理旧模板库忽略: " + e.getMessage());
        }
    }

    private static String migrationFingerprint() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            Resource[] resources = new PathMatchingResourcePatternResolver()
                    .getResources("classpath*:db/migration/*.sql");
            Arrays.sort(resources, Comparator.comparing(r -> r.getFilename() == null ? "" : r.getFilename()));
            for (Resource r : resources) {
                String name = r.getFilename() == null ? "" : r.getFilename();
                md.update(name.getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0);
                try (InputStream in = r.getInputStream()) {
                    md.update(in.readAllBytes());
                }
                md.update((byte) 0);
            }
            return HexFormat.of().formatHex(md.digest()).substring(0, 12);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("计算迁移指纹失败", e);
        }
    }

    private static Connection open(String host, String port, String db, String user, String pass)
            throws SQLException {
        return DriverManager.getConnection(jdbcUrl(host, port, db), user, pass);
    }

    private static String jdbcUrl(String host, String port, String db) {
        return "jdbc:postgresql://" + host + ":" + port + "/" + db;
    }

    private static void exec(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }
}

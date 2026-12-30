package com.jc.oa;

import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * msg 域集成测试公共夹具 (D-msg) —— 照 FinTestSupport 模式: 真 HTTP + Session Cookie。
 * 无域 seed (契约 message.md §1: 原站抓包 0 行, 演示数据由 publish 造);
 * @BeforeEach 清 V6 两表 + 复位 identity 序列 (显式 id 桩防撞; 他域测试不种这两表, 全表清安全)。
 * 账号按需现建 (msg_smoke 主视角 / msg_peer 他人视角), 启用账号计数动态算 (publish inserted 口径)。
 */
public abstract class MsgTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "msg_smoke";
    protected static final String SMOKE_NAME = "消息冒烟账号";
    protected static final String PEER_USER = "msg_peer";
    protected static final String PEER_NAME = "消息对端账号";
    protected static final String SMOKE_PASSWORD = "MsgSmoke123";

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected DataSource dataSource;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    protected String peerCookie;

    @BeforeEach
    void establishSmokeSessions() {
        // V6 双表全量清 + 序列复位 (显式 id 桩 9100 段防撞 identity 动态行)
        cleanTables("sys_message_status", "sys_message");
        resetSequence("sys_message_status");
        resetSequence("sys_message");
        cookie = loginAs(SMOKE_USER, SMOKE_NAME);
        peerCookie = loginAs(PEER_USER, PEER_NAME);
    }

    /** 现建/复用账号并登录, 回 Session Cookie (造数保持 jdbc 直插原形; 登录段走基类单源) */
    private String loginAs(String username, String nickname) {
        List<Long> ids = jdbc.queryForList(
                "select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(SMOKE_PASSWORD));
        }
        // 批 3 写闸: /api/msg/publish 挂 notice 点, 探针账号挂 admin 基线过闸 (恒通)
        grantAdminRole(username);
        return loginSession(username, SMOKE_PASSWORD);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String sessionCookie, String key) {
        return TestTableReader.rows(rest, cookieHeader(sessionCookie), key);
    }

    /** 启用账号总数 (publish inserted 口径: status=0 且未逻辑删) */
    protected int activeUserCount() {
        return jdbc.queryForObject(
                "select count(*) from sys_user where status = 0 and deleted = false", Integer.class);
    }

    /** 直插一条指定收件人的消息 (显式 id 9100 段; OVERRIDING 防序列撞) */
    protected void insertMessage(long id, long receiverId, String title, String createdAt) {
        jdbc.update("""
                insert into sys_message (id, msg_type, category, title, content, jump_url,
                    receiver_id, sender_id, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, 'notice_broadcast', 0, ?, ?, '', ?, 1, ?::timestamptz)
                """, id, title, title, receiverId, createdAt);
    }

    /** 冒烟账号 id 反查 */
    protected long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

}

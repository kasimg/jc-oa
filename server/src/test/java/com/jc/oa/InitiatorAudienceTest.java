package com.jc.oa;

import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.InitiatorAudienceSource;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * INITIATOR 受众解析 (缺陷四, 昵称重名误发): 有 initiatorId 直取; 无 id 按显示名反查启用账号 ——
 * 唯一命中照发, 命中多人 (歧义) 一条不发 (宁可不发, 不发给无关的人), 无人命中空集。
 * 真 PG: sys_user.nickname 无唯一索引 (仅应用层 SYS-0118 拦 sysadmin 建号), 老数据/别路建号可重名。
 */
public class InitiatorAudienceTest extends OaIntegrationTest {

    private static final String DUP_NAME = "受众重名甲";
    private static final String ONE_NAME = "受众唯一乙";

    @Autowired
    private InitiatorAudienceSource audience;

    @BeforeEach
    void cleanFixtures() {
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'init_aud_%')");
        jdbc.update("delete from sys_user where username like 'init_aud_%'");
    }

    @Test
    void idScopeWinsEvenWhenNameIsAmbiguous() {
        long first = insertUser("init_aud_dup1", DUP_NAME, 0);
        insertUser("init_aud_dup2", DUP_NAME, 0);

        assertThat(audience.resolve(null,
                Map.of(NotifyConstants.SCOPE_INITIATOR_ID, first, NotifyConstants.SCOPE_INITIATOR_NAME, DUP_NAME)))
                .containsExactly(first);
    }

    @Test
    void uniqueNameResolvesToSingleActiveAccount() {
        long only = insertUser("init_aud_one", ONE_NAME, 0);

        assertThat(audience.resolve(null, Map.of(NotifyConstants.SCOPE_INITIATOR_NAME, ONE_NAME)))
                .containsExactly(only);
    }

    @Test
    void ambiguousNameSendsToNobody() {
        insertUser("init_aud_dup1", DUP_NAME, 0);
        insertUser("init_aud_dup2", DUP_NAME, 0);

        assertThat(audience.resolve(null, Map.of(NotifyConstants.SCOPE_INITIATOR_NAME, DUP_NAME))).isEmpty();
    }

    @Test
    void disabledNamesakeDoesNotMakeNameAmbiguous() {
        long active = insertUser("init_aud_dup1", DUP_NAME, 0);
        insertUser("init_aud_dup2", DUP_NAME, 1);

        assertThat(audience.resolve(null, Map.of(NotifyConstants.SCOPE_INITIATOR_NAME, DUP_NAME)))
                .containsExactly(active);
    }

    @Test
    void unknownNameAndBlankNameResolveToNobody() {
        assertThat(audience.resolve(null, Map.of(NotifyConstants.SCOPE_INITIATOR_NAME, "受众查无此人"))).isEmpty();
        assertThat(audience.resolve(null, Map.of(NotifyConstants.SCOPE_INITIATOR_NAME, "  "))).isEmpty();
        assertThat(audience.resolve(null, Map.of())).isEmpty();
    }

    /** 直插账号桩 (仅受众反查所需列; 列集照 MsgTestSupport 同款) */
    private long insertUser(String username, String nickname, int status) {
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                    must_change_password, created_at, updated_at, deleted)
                values (?, ?, 0, ?, ?, false, now(), now(), false)
                """, username, nickname, status, passwordEncoder.encode(ADMIN_INIT_PASSWORD));
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }
}

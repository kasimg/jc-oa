package com.jc.oa;

import com.jc.oa.system.sysadmin.service.PostRoleLinkWriteService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PostRoleLinkWriteService.syncIfPostMoved 事务原子回滚测试 (ticket 06 / ADR 0024):
 * 修复前 syncIfPostMoved 无 @Transactional, 自调用 syncPostChanged 绕过 Spring AOP 代理,
 * 中途写操作日志抛错会导致 sys_user_role 换绑与 sysadmin.account 载体 logs 无法回滚。
 */
@Tag("data-safety")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostRoleLinkRollbackTest extends OaIntegrationTest {

    private static final String FAIL_MARKER = "TX_ROLLBACK_TEST_SOURCE";

    @Autowired
    PostRoleLinkWriteService postRoleLinkWriteService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeAll
    void setup() {
        PostRoleLinkSeed.run(jdbc, passwordEncoder);
    }

    @Test
    @DisplayName("syncIfPostMoved 中途写 sys_oper_log 抛错时, 角色换绑、账号日志与操作日志整体原子回滚")
    void syncIfPostMovedRollsBackAtomicallyOnMidTxFailure() {
        long userId = jdbc.queryForObject(
                "select id from sys_user where username = ?", Long.class, "prl_emp");
        long empId = jdbc.queryForObject(
                "select id from hros_employee where sys_user_id = ?", Long.class, userId);
        long oldPostId = jdbc.queryForObject(
                "select id from hros_position where job_title_number = ?", Long.class, PostRoleLinkSeed.POST_A_NO);
        long newPostId = jdbc.queryForObject(
                "select id from hros_position where job_title_number = ?", Long.class, PostRoleLinkSeed.POST_B_NO);

        Long roleBefore = jdbc.queryForObject(
                "select role_id from sys_user_role where user_id = ?", Long.class, userId);
        int accountLogsBefore = accountLogCount(userId);
        long operLogFloor = jdbc.queryForObject("select coalesce(max(id), 0) from sys_oper_log", Long.class);

        installFailureTrigger();
        try {
            assertThatThrownBy(() -> postRoleLinkWriteService.syncIfPostMoved(
                    userId, empId, oldPostId, newPostId, FAIL_MARKER))
                    .hasMessageContaining("simulated oper_log failure");
        } finally {
            dropFailureTrigger();
        }

        Long roleAfter = jdbc.queryForObject(
                "select role_id from sys_user_role where user_id = ?", Long.class, userId);
        int accountLogsAfter = accountLogCount(userId);
        long operLogsAfter = jdbc.queryForObject(
                "select count(*) from sys_oper_log where id > ? and oper_param like ?",
                Long.class, operLogFloor, "%" + FAIL_MARKER + "%");

        assertThat(roleAfter).as("角色换绑必须随异常回滚").isEqualTo(roleBefore);
        assertThat(accountLogsAfter).as("账号日志必须随异常回滚").isEqualTo(accountLogsBefore);
        assertThat(operLogsAfter).as("操作日志必须随异常回滚").isZero();
    }

    private void installFailureTrigger() {
        jdbc.execute("""
                create or replace function pg_temp_fail_post_role_oper_log()
                returns trigger as $$
                begin
                    if new.oper_param like '%%%s%%' then
                        raise exception 'simulated oper_log failure';
                    end if;
                    return new;
                end;
                $$ language plpgsql;
                """.formatted(FAIL_MARKER));
        jdbc.execute("""
                create trigger trg_fail_post_role_oper_log
                before insert on sys_oper_log
                for each row execute function pg_temp_fail_post_role_oper_log()
                """);
    }

    private void dropFailureTrigger() {
        jdbc.execute("drop trigger if exists trg_fail_post_role_oper_log on sys_oper_log");
        jdbc.execute("drop function if exists pg_temp_fail_post_role_oper_log()");
    }

    private int accountLogCount(long userId) {
        var counts = jdbc.queryForList("""
                select coalesce(jsonb_array_length(data -> 'logs'), 0)
                  from sys_field_data
                 where biz_object = 'sysadmin.account' and biz_id = ? and deleted = false
                """, Integer.class, userId);
        return counts.isEmpty() ? 0 : counts.get(0);
    }
}

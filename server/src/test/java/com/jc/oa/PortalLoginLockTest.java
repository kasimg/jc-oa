package com.jc.oa;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import java.sql.Timestamp;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 门户登录防爆破测试 (E6, 契约 suppliers.md §2 / portal.md): 连续失败 5 次锁 10min,
 * 锁定态 SUP-0009 与解锁两态 (到期自愈 / 成功登录清零), 阈值边界 (4 次不锁且成功清计数),
 * 以及门户与主站共用 sys_user 一行的跨端锁定效应; 密码验对即清零旧错次 (B6b, 未启用档不计入;
 * 2026-11-12 待完善无待审单档放行登录, 成功路径同样清零)。
 */
@Tag("data-safety")
public class PortalLoginLockTest extends SupplierTestSupport {

    private static final String PWD = "Portal123";

    @Test
    void fiveFailuresLockAndSixthEvenWithRightPasswordIsRefused() {
        String account = activePortalAccount("门户锁定档甲");
        for (int i = 0; i < 5; i++) {
            assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        }
        Map<String, Object> row = lockRow(account);
        assertThat(row.get("pwd_wrong_count")).as("达阈值即把计数归零, 锁定窗口内不叠加").isEqualTo(0);
        Instant until = instant(row.get("locked_until"));
        assertThat(until).as("locked_until 落库在未来").isAfter(Instant.now());
        assertThat(until).isBefore(Instant.now().plus(Duration.ofMinutes(11)));

        // 锁定中: 正确密码同样拒绝 (锁定检查先于凭证校验, 与主站 AuthService 同顺序)
        String locked = login(account, PWD);
        assertThat(read(locked, "$.code", String.class)).isEqualTo("SUP-0009");
        assertThat(read(locked, "$.message", String.class)).isEqualTo("失败次数过多, 账号已锁定 10 分钟");
        // 锁定期内的重试不延长窗口 (否则可被无限续期)
        assertThat(instant(lockRow(account).get("locked_until"))).isEqualTo(until);
        // 同一 sys_user 行: 主站登录端同样被拦 (跨端效应, 契约 §2 记为设计后果)
        assertThat(code(postAnon("/api/auth/login", Map.of("username", account, "password", PWD))))
                .isEqualTo("SYS-0003");
    }

    @Test
    void successBeforeThresholdResetsTheCounter() {
        String account = activePortalAccount("门户锁定档乙");
        for (int i = 0; i < 4; i++) {
            assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        }
        Map<String, Object> row = lockRow(account);
        assertThat(row.get("pwd_wrong_count")).isEqualTo(4);
        assertThat(row.get("locked_until")).isNull();
        // 成功登录 → 计数清零
        assertThat(code(login(account, PWD))).isEqualTo("OK");
        assertThat(lockRow(account).get("pwd_wrong_count")).isEqualTo(0);
        // 再失败 4 次仍不锁 (证明上一轮计数确实被清而非累加到 8)
        for (int i = 0; i < 4; i++) {
            assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        }
        assertThat(lockRow(account).get("locked_until")).isNull();
    }

    @Test
    void rightPasswordOnPendingArchiveSucceedsAndClearsEarlierFailures() {
        // 2026-11-12: 待完善档 (激活未首填) 密码验对 → 放行登录成功, 验对即清零旧错次。
        // 改前 (B6b): 验对不计数也不清零 + 提示与错密码同为 SUP-0008 —— 用户以为密码错了接着试,
        // 错 4 次 + 对 1 次 (被拒) + 错 1 次 = 凑满 5 次锁 10 分钟, 之后正确密码也只能拿 SUP-0009
        Map<String, Object> invited = invite("门户锁定档丁");
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"), "password", PWD));
        String account = (String) invited.get("account");
        for (int i = 0; i < 4; i++) {
            assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        }
        assertThat(lockRow(account).get("pwd_wrong_count")).isEqualTo(4);
        assertThat(code(login(account, PWD))).as("待完善无单放行").isEqualTo("OK");
        assertThat(lockRow(account).get("pwd_wrong_count")).as("验对即清零, 本次不计入").isEqualTo(0);
        assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        assertThat(lockRow(account).get("locked_until")).as("第 5 次错不凑满阈值").isNull();
        assertThat(code(login(account, PWD))).as("未被锁: 成功登录").isEqualTo("OK");
        assertThat(lockRow(account).get("pwd_wrong_count")).isEqualTo(0);
    }

    @Test
    void lockExpiresByItselfAndSuccessClearsLockedUntilToNull() {
        String account = activePortalAccount("门户锁定档丙");
        for (int i = 0; i < 5; i++) {
            assertThat(code(login(account, "wrong"))).isEqualTo("SUP-0008");
        }
        assertThat(code(login(account, PWD))).isEqualTo("SUP-0009");
        // 时间推移 (10min 到期) 后自愈: 无需定时任务清锁定
        jdbc.update("update sys_user set locked_until = now() - interval '1 minute' where username = ?",
                account);
        assertThat(code(login(account, PWD))).isEqualTo("OK");
        // 成功登录显式 SET NULL (MP NOT_NULL 策略会跳过实体 null 字段 → 不写 wrapper 就清不掉)
        assertThat(lockRow(account).get("locked_until")).isNull();
    }

    // ---------------------------------------------------------------- 夹具

    /** 建并启用一个门户账号 (邀约 → 自设密码激活 → 门户会话首填资料 → 商务确认置启用), 返回 s00xx 账号 */
    private String activePortalAccount(String name) {
        // activate 会给 s00xx 挂 supplier 角色 (BP3), 但测试库只跑 Flyway 不灌 seed,
        // 角色点集载体缺 → 首填 change-submit 过不了写闸; 补最小点集 (夹具单源 SupplierTestSupport)
        seedSupplierSelfEdit();
        Map<String, Object> invited = invite(name);
        String sid = (String) invited.get("id");
        // BP2 B 案 (2026-10-16): activate 只建号+建会话不建单, 初始完善单由资料页首填
        // /change-submit 承载 —— 本夹具要的是「启用档」 (锁定用例须成功登录可复验),
        // 故走满首填 + 商务 confirm 把档案推到启用 (待完善无单如今也能登录, 但状态不同)
        ResponseEntity<String> activated = rest.postForEntity("/api/portal/activate", Map.of(
                "token", invited.get("token"), "password", PWD), String.class);
        assertThat(activated.getStatusCode().value()).isEqualTo(200);
        postAs(sessionCookie(activated.getHeaders()), "/api/supplier/change-submit",
                profileBody(sid, name));
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs"))
                .get(0)).get("id");
        post("/api/supplier/change-review", Map.of("id", sid, "req", reqCode, "action", "confirm"));
        return (String) invited.get("account");
    }

    private String login(String account, String password) {
        return postAnon("/api/portal/login", Map.of("account", account, "password", password));
    }

    private Map<String, Object> lockRow(String account) {
        return jdbc.queryForMap("select pwd_wrong_count, locked_until from sys_user where username = ?",
                account);
    }

    private Instant instant(Object value) {
        return ((Timestamp) value).toInstant();
    }
}

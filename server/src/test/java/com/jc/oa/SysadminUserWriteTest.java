package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.system.entity.SysUserEntity;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-auth 系统管理域**账号写端点**验收 (契约 §2: user-create / user-update / user-toggle /
 * user-reset-password), 逐错误码 + 逐字段留痕 + 落库回读。
 *
 * <p>每个用例用各自独立账号名, 互不依赖执行顺序 (同类内方法顺序不保证)。</p>
 */
public class SysadminUserWriteTest extends SysadminTestSupport {

    @Test
    void userCreateRejectsMalformedInput() throws Exception {
        assertThat(createCode(Map.of("user", "BAD NAME", "name", "x", "role", "business", "password", PW)))
                .isEqualTo("SYS-0101");
        assertThat(createCode(Map.of("user", "qa.phone", "name", "手机错", "role", "business",
                "phone", "123", "password", PW))).isEqualTo("SYS-0102");
        assertThat(createCode(Map.of("user", "qa.short", "name", "短密码", "role", "business",
                "password", "123"))).isEqualTo("SYS-0103");
        assertThat(createCode(Map.of("user", "qa.norole", "name", "无此角色",
                "role", "no_such_role", "password", PW))).isEqualTo("SYS-0107");
        // 必填空值四条人话码 (F163: 照 SRC SysAdmin.vue:250-259 逐字, 不落 COMMON-0001), 顺序同源
        assertThat(message(create(Map.of("user", "qa.blank", "password", PW)))).isEqualTo("姓名必填");
        assertThat(message(create(Map.of("name", "无账号", "password", PW)))).isEqualTo("登录账号必填");
        // 姓名与账号同空 → 姓名先拦 (前端校验顺序同源)
        assertThat(message(create(Map.of("password", PW)))).isEqualTo("姓名必填");
        assertThat(message(create(Map.of("user", "qa.nopwd", "name", "无密码")))).isEqualTo("初始密码至少 6 位");
        assertThat(message(create(Map.of("user", "qa.norole2", "name", "无角色", "password", PW))))
                .isEqualTo("角色必选");
    }

    @Test
    void userCreatePersistsRowWithAuditLog() throws Exception {
        JsonNode created = postJson("/api/sysadmin/user-create", Map.of("user", "qa.newbie", "name", "新人",
                "role", "business", "password", PW));
        assertThat(created.path("id").asInt()).isPositive();
        assertThat(createCode(Map.of("user", "qa.newbie", "name", "撞名", "role", "business",
                "password", PW))).isEqualTo("SYS-0010");

        JsonNode row = userRow("qa.newbie");
        assertThat(row.path("createdBy").asText()).isEqualTo("QA 系统管理");
        assertThat(row.path("logs").get(0).path("field").asText()).isEqualTo("创建账号");
        assertThat(row.path("logs").get(0).path("to").asText()).isEqualTo("qa.newbie / 新人 / 商务专员");
        assertThat(row.path("enabled").asBoolean()).isTrue();
    }

    @Test
    void duplicateDisplayNameRejected() throws Exception {
        // 2026-10-31 权限验收 P0: 项目/合同行按显示名判「本人涉及」, 同名账号互看数据 ——
        // 建号/改名都必须拦重名; 改名撞自己当前名不拦 (exclude 本人)
        int first = createUser("qa.dup1", "重名闸甲", "pm").path("id").asInt();
        assertThat(createCode(Map.of("user", "qa.dup2", "name", "重名闸甲", "role", "pm", "password", PW)))
                .isEqualTo("SYS-0118");
        int other = createUser("qa.dup3", "重名闸丙", "pm").path("id").asInt();
        assertThat(postJson("/api/sysadmin/user-update", Map.of("id", other, "name", "重名闸甲", "enabled", true))
                .path("code").asText()).isEqualTo("SYS-0118");
        // 自己的名字原样保存放行 (只改别的字段也一样)
        assertThat(postJson("/api/sysadmin/user-update", Map.of("id", first, "name", "重名闸甲",
                "phone", "19900001054", "enabled", true)).path("displayName").asText()).isEqualTo("重名闸甲");
    }

    @Test
    void userUpdateRecordsFieldLogsAndClearsOptionalColumns() throws Exception {
        int id = createUser("qa.upd", "更新前", "business").path("id").asInt();
        JsonNode updated = postJson("/api/sysadmin/user-update", Map.of("id", id, "name", "改名后",
                "role", "pm", "phone", "19900001054", "email", "qa@x.com", "enabled", true));
        assertThat(updated.path("displayName").asText()).isEqualTo("改名后");
        assertThat(updated.path("role").asText()).isEqualTo("pm");
        assertThat(updated.path("phone").asText()).isEqualTo("19900001054");
        assertThat(updated.path("logs").toString())
                .contains("姓名").contains("角色").contains("手机号").contains("创建账号");

        // 清空手机号/邮箱: 响应行 + 重读都必须真清 (MP updateById NOT_NULL 会静默跳过 null)
        JsonNode cleared = postJson("/api/sysadmin/user-update", Map.of("id", id, "name", "改名后",
                "role", "pm", "phone", "", "email", "", "enabled", true));
        assertThat(cleared.path("phone").asText()).isEmpty();
        assertThat(cleared.path("email").asText()).isEmpty();
        assertThat(userRow("qa.upd").path("phone").asText()).isEmpty();

        assertThat(postJson("/api/sysadmin/user-update", Map.of("id", 999999, "name", "x", "enabled", true))
                .path("code").asText()).isEqualTo("SYS-0106");

        // 改号同拦姓名必填 (SRC saveUser 首行两形态同拦), 且先于账号存在性判定
        assertThat(postJson("/api/sysadmin/user-update", Map.of("id", id, "name", "", "enabled", true))
                .path("code").asText()).isEqualTo("SYS-0108");
    }

    @Test
    void userToggleAndResetPasswordUpholdLoginChain() throws Exception {
        int id = createUser("qa.tgl", "开关号", "employee").path("id").asInt();
        JsonNode toggled = postJson("/api/sysadmin/user-toggle", Map.of("id", id));
        assertThat(toggled.path("enabled").asBoolean()).isFalse();
        assertThat(toggled.path("logs").toString()).contains("停用");
        assertThat(userRow("qa.tgl").path("enabled").asBoolean()).isFalse();
        postJson("/api/sysadmin/user-toggle", Map.of("id", id, "enabled", true));

        // 重置口令: 清失败计数 + 解锁 locked_until (同 NOT_NULL 陷阱), 并要求本人首登改密
        // 短口令文案照前端重置弹窗 (SRC doReset), 与建号「初始密码至少 6 位」同码不同文
        assertThat(postJson("/api/sysadmin/user-reset-password", Map.of("id", id, "newPassword", "123"))
                .path("message").asText()).isEqualTo("新密码至少 6 位");
        sysUserMapper.update(null, Wrappers.<SysUserEntity>lambdaUpdate().eq(SysUserEntity::getId, (long) id)
                .set(SysUserEntity::getLockedUntil, LocalDateTime.now().plusDays(1)));
        JsonNode reset = postJson("/api/sysadmin/user-reset-password",
                Map.of("id", id, "newPassword", "NewPwd123"));
        assertThat(reset.path("locked").asBoolean()).isFalse();
        assertThat(reset.path("logs").toString()).contains("重置密码").contains("******");
        assertThat(userRow("qa.tgl").path("locked").asBoolean()).isFalse();

        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", "qa.tgl", "password", "NewPwd123"), String.class);
        assertThat(login.getBody()).contains("\"code\":\"OK\"").contains("\"mustChangePassword\":true");
    }

    @Test
    void mustChangePwdParamSemantics() throws Exception {
        // 建号显式 false = 免强制 (oa-src d216db5 同型); 缺省仍强制 (jc-oa 基线本就恒强制, 与 oa-src opt-in 相反)
        postJson("/api/sysadmin/user-create", Map.of("user", "qa.noforce", "name", "免改密",
                "role", "business", "password", PW, "mustChangePwd", false));
        assertThat(mustFlag("qa.noforce")).isFalse();
        assertThat(rest.postForEntity("/api/auth/login",
                Map.of("username", "qa.noforce", "password", PW), String.class).getBody())
                .contains("\"mustChangePassword\":false");

        createUser("qa.force", "强制号", "employee");
        assertThat(mustFlag("qa.force")).isTrue();
        // 重置恒置位 (翻案, 严于 oa-src): 入参传 false 也钉在改密页
        postJson("/api/sysadmin/user-reset-password",
                Map.of("id", userId("qa.force"), "newPassword", "NewPwd123", "mustChangePwd", false));
        assertThat(rest.postForEntity("/api/auth/login",
                Map.of("username", "qa.force", "password", "NewPwd123"), String.class).getBody())
                .contains("\"mustChangePassword\":true");
    }

    /** 落库回读 (mustChangePwd 键只在 §1-D me 的 MeUser 上, users 列表行没有, 只能查库) */
    private boolean mustFlag(String username) {
        SysUserEntity user = sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery().eq(SysUserEntity::getUsername, username));
        assertThat(user).as("账号 " + username).isNotNull();
        return Boolean.TRUE.equals(user.getMustChangePassword());
    }

    private JsonNode create(Map<String, Object> body) throws IOException {
        return postJson("/api/sysadmin/user-create", body);
    }

    private String createCode(Map<String, Object> body) throws IOException {
        return create(body).path("code").asText();
    }

    /** 失败封套的 message (断言与前端逐字同文案) */
    private String message(JsonNode node) {
        return node.path("message").asText();
    }
}

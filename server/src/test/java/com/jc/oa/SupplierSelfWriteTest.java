package com.jc.oa;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商自助写口归属闸 (2026-11-07 B6b 收尾从严刀): /draft-save 与 /change-submit 由供应商会话调用时,
 * 写入目标必须是会话 sid 两级解析出的自己的档 —— A 传 B 的编号替 B 存草稿 / 提交变更一律 SUP-0002
 * (别家档对供应商「不存在」, 与不存在的编号同码同文); 内部角色 (商务直改 / 商务总监代填) 按原有功能点照常操作。
 * 供应商会话判据以角色为准 (同日从严刀续): 挂供应商角色但 sid 解析不出 (身份链断) 写谁都拒、读侧一键不发。
 * 商务两角色用专用测试角色 (sw_ 前缀, base + 点集照 db/seed/auth.sql 原有), 不动预置角色载体。
 */
@Tag("data-safety")
class SupplierSelfWriteTest extends SupplierTestSupport {

    private static final String PWD = "Portal123";
    /** 档案名全库唯一 (邀约名称查重 SUP-0001): 每例新邀两家, 序号区分 */
    private static final AtomicInteger SEQ = new AtomicInteger();

    private String sidA;
    private String nameA;
    private String sidB;
    private String nameB;
    private String sessionA;

    @BeforeEach
    void twoPortalSuppliers() {
        seedSupplierSelfEdit();
        int n = SEQ.incrementAndGet();
        nameA = "归属闸档甲" + n;
        nameB = "归属闸档乙" + n;
        Map<String, Object> a = invite(nameA);
        Map<String, Object> b = invite(nameB);
        sidA = (String) a.get("id");
        sidB = (String) b.get("id");
        sessionA = activate(a);
        activate(b);
    }

    @Test
    @DisplayName("A 替 B 存草稿 → SUP-0002, B 的草稿列不动; 与不存在的编号同码同文 (不给探子存在性信号)")
    void draftForOtherSupplierIsRejected() {
        String body = postAs(sessionA, "/api/supplier/draft-save", profileBody(sidB, nameB));
        assertThat(code(body)).isEqualTo("SUP-0002");
        assertThat(draftOf(sidB)).isNull();
        String ghost = postAs(sessionA, "/api/supplier/draft-save", profileBody("S-9999", "不存在的档"));
        assertThat(code(ghost)).isEqualTo("SUP-0002");
        assertThat(read(ghost, "$.message", String.class)).isEqualTo(read(body, "$.message", String.class));
    }

    @Test
    @DisplayName("A 替 B 提交变更 → SUP-0002, B 不产变更单")
    void changeForOtherSupplierIsRejected() {
        assertThat(code(postAs(sessionA, "/api/supplier/change-submit", profileBody(sidB, nameB))))
                .isEqualTo("SUP-0002");
        assertThat((List<?>) supplierRow(sidB).get("changeReqs")).isEmpty();
    }

    @Test
    @DisplayName("A 给自己: 存草稿 OK → 提交变更 OK (产单 + 草稿清空)")
    void ownArchiveWritesPass() {
        assertThat(code(postAs(sessionA, "/api/supplier/draft-save", profileBody(sidA, nameA))))
                .isEqualTo("OK");
        assertThat(draftOf(sidA)).contains(nameA);
        assertThat(code(postAs(sessionA, "/api/supplier/change-submit", profileBody(sidA, nameA))))
                .isEqualTo("OK");
        assertThat((List<?>) supplierRow(sidA).get("changeReqs")).hasSize(1);
        assertThat(draftOf(sidA)).isNull();
    }

    @Test
    @DisplayName("商务角色按原有点照常: 商务总监 (selfEdit) 给 B 存草稿 / 提交变更 OK; 商务 (edit) 直改 B OK")
    void internalRolesKeepTheirPath() {
        String bdirector = roleSession("sw_bdir", "归属闸商务总监", "sw_bdirector", "bdirector",
                "act:supplier.edit", "act:supplier.selfEdit");
        String business = roleSession("sw_biz", "归属闸商务", "sw_business", "business", "act:supplier.edit");
        assertThat(code(postAs(bdirector, "/api/supplier/draft-save", profileBody(sidB, nameB)))).isEqualTo("OK");
        assertThat(draftOf(sidB)).contains(nameB);
        assertThat(code(postAs(bdirector, "/api/supplier/change-submit", profileBody(sidB, nameB)))).isEqualTo("OK");
        assertThat((List<?>) supplierRow(sidB).get("changeReqs")).hasSize(1);
        // 商务直改 /save (supplier.edit 原有点): 归属闸不挂 /save, 内部会话 sid 也为空
        assertThat(code(postAs(business, "/api/supplier/save", profileBody(sidB, nameB)))).isEqualTo("OK");
        // 读侧照常: 商务看全量档案 (内部视图, 不吃供应商白名单)
        assertThat(idsOf(business, "suppliers")).contains(sidA, sidB);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("供应商角色但 sid 解析不出 (身份链断): 两写口写谁都 SUP-0002 (与越权同码同文), 读侧一键不发; 正常供应商不受影响")
    void brokenChainSupplierFailsClosed() {
        // 演示供应商形状账号: 挂 supplier 角色 + user_type=1, 但用户名非 s00xx、无联系人挂载 → sid 两级都解析不出。
        // 修前: 被当内部角色 —— 凭 selfEdit 点替任意档存草稿 / 提交变更, 读侧 scope=all 键整键原样下发
        String broken = roleSession("sw_nosid", "归属闸身份链断", "supplier", "supplier", "act:supplier.selfEdit");
        jdbc.update("update sys_user set user_type = 1 where username = 'sw_nosid'");
        String overreach = postAs(sessionA, "/api/supplier/draft-save", profileBody(sidB, nameB));
        for (Map.Entry<String, String> target : Map.of(sidA, nameA, sidB, nameB).entrySet()) {
            String draft = postAs(broken, "/api/supplier/draft-save", profileBody(target.getKey(), target.getValue()));
            assertThat(code(draft)).isEqualTo("SUP-0002");
            assertThat(read(draft, "$.message", String.class)).isEqualTo(read(overreach, "$.message", String.class));
            assertThat(code(postAs(broken, "/api/supplier/change-submit", profileBody(target.getKey(), target.getValue()))))
                    .isEqualTo("SUP-0002");
            assertThat(draftOf(target.getKey())).isNull();
            assertThat((List<?>) supplierRow(target.getKey()).get("changeReqs")).isEmpty();
        }
        // 读侧: 供应商档案 / 客户 / 项目 / 结算 / 字典一键不发; 草稿读口按 sid 定档, 同样拿不到
        for (String key : List.of("suppliers", "customers", "projects", "settleApplies", "DICT")) {
            assertThat(TestTableReader.rows(rest, cookieHeader(broken), key)).as(key).isNull();
        }
        Map<String, Object> draftRead = read(getAs(broken, "/api/portal/draft"), "$.data", Map.class);
        assertThat(draftRead.get("id")).isNull();
        assertThat(draftRead.get("draft")).isNull();
        // 正常供应商 (门户 s00xx 会话, sid 解析得出) 不受影响: 只见本档
        assertThat(idsOf(sessionA, "suppliers")).containsExactly(sidA);
    }

    // ---------------------------------------------------------------- 夹具

    /** 自设密码激活 (档案停在待完善, 激活即登录), 返回门户会话 cookie */
    private String activate(Map<String, Object> invited) {
        ResponseEntity<String> resp = rest.postForEntity("/api/portal/activate",
                Map.of("token", invited.get("token"), "password", PWD), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return sessionCookie(resp.getHeaders());
    }

    private String draftOf(String code) {
        return jdbc.queryForObject("select draft_payload::text from sup_supplier where id = ?",
                String.class, Long.parseLong(code.substring(2)));
    }

    /** 指定会话读 GET /api/&lt;key&gt; 行的 id 列 (整键不发即 NPE 失败, 只给「应当可读」的腿用) */
    @SuppressWarnings("unchecked")
    private List<String> idsOf(String session, String key) {
        return ((List<Map<String, Object>>) TestTableReader.rows(rest, cookieHeader(session), key)).stream()
                .map(r -> String.valueOf(r.get("id"))).toList();
    }

    /** 账号 + 角色 (角色缺则建专用测试角色; base + 点集载体幂等覆盖) → 登录会话; 账号非联系人、user_type=0 */
    private String roleSession(String username, String nickname, String roleKey, String base, String... points) {
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, created_at, updated_at)
                select ?, ?, 900, 1, 0, false, now(), now()
                where not exists (select 1 from sys_role where role_key = ? and deleted = false)
                """, nickname, roleKey, roleKey);
        seedRoleCarrier(roleKey, base, points);
        ensureUser(username, nickname, PWD);
        jdbc.update("delete from sys_user_role where user_id = (select id from sys_user where username = ?)", username);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = ? and r.deleted = false
                """, username, roleKey);
        return loginSession(username, PWD);
    }
}

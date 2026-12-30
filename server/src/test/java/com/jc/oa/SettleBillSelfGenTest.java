package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单生成资格闸集成测试 (2026-11-07 从严刀, STL-0027): /bill-generate 的供应商会话
 * 只能给自己成单 —— A 替 B 传 sid 被拒 (不发单不触发 B 的结算链/协议号回写), A 给自己正常;
 * 供应商角色但 sid 解析不出 (身份链断) 给谁都拒 (同日从严刀续, 判据以角色为准);
 * admin 无 sid 不设此闸 (V74 修数通路现状不变)。
 * sid 权威链 = sup_contact.user_id 挂载 (SupplierScopeService 两级之一, 测试库走这级)。
 * 2026-12-11 账户发起时绑续钉 (STL-0039): acct 必选且须属本供应商 (关系行首条/载体备用账户),
 * 备用账户无关系行 aid 占 0 快照为准。
 */
public class SettleBillSelfGenTest extends SettleTestSupport {

    /** 供应商 A 会话账号: 建号 + 挂 9101 档联系人 + 授 supplier 角色 (写闸 bases=["supplier"]) */
    private static final String SUP_A = "selfgen_sup_a";
    private String supACookie;

    private String supplierASession() {
        if (supACookie != null) {
            return supACookie;
        }
        long userId = ensureUser(SUP_A, "自单闸供应商A", SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, SUP_A);
        supACookie = loginSession(SUP_A, SMOKE_PASSWORD);
        return supACookie;
    }

    /** 供应商会话 POST (业务失败也恒 200, 断言交给 envelope code) */
    private String supPost(String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(supplierASession())), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @Test
    void supplierRejectedForOthersAllowedForSelf() {
        insertSup(9101, "自单闸供应商A", "张三", "4402****9101");
        // insertSup 桩联系人手机号同值, 双档同例须错开 (uk_sup_contact_phone) —— 先改 A 再插 B
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "自单闸供应商B", "李四", "4402****9102");
        insertProject(9101, "PRJ-Q1", "自单闸项目");
        insertApply(9301, "SA-2607-901", 9101, "自单闸供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");

        // A 替 B 传 sid → STL-0027, 一张单都不落 (B 的结算链与协议回写不触发)
        String rejected = supPost("/api/settle/bill-generate", Map.of("sup", "S-9102", "acct", "4402****9102"));
        assertThat(code(rejected)).isEqualTo("STL-0027");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill", Integer.class)).isEqualTo(0);

        // A 给自己 → 正常成单
        String self = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(self)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select supplier_id from settle_bill where code = 'SB-2607-S9101'", Long.class)).isEqualTo(9101);
    }

    @Test
    void adminRepairPathUnchanged() {
        insertSup(9102, "自单闸供应商B", "李四", "4402****9102");
        insertProject(9102, "PRJ-Q2", "自单闸项目乙");
        insertApply(9302, "SA-2607-902", 9102, "自单闸供应商B", 9102, "2026-07", 5, 1, "镇江嘉创", 1, "50000");
        // 冒烟账号 = admin 基线, sid 解析为空 (无联系人挂载、非 s00xx 形状) → 不设此闸, 修数通路照旧
        String out = post("/api/settle/bill-generate", Map.of("sup", "S-9102", "acct", "4402****9102"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select supplier_id from settle_bill where code = 'SB-2607-S9102'", Long.class)).isEqualTo(9102);
    }

    @Test
    void brokenChainSupplierRoleRejected() {
        // 2026-11-07 从严刀续: 挂 supplier 角色但 sid 解析不出 (非 s00xx、无联系人挂载 = 身份链断) —— 修前被当
        // 非供应商账号放行 (写闸 bases=["supplier"] 过, 资格闸 sid 为空不设闸), 能给任意档成单; 现同码同文拒
        insertSup(9102, "自单闸供应商B", "李四", "4402****9102");
        insertProject(9102, "PRJ-Q2", "自单闸项目乙");
        insertApply(9302, "SA-2607-902", 9102, "自单闸供应商B", 9102, "2026-07", 5, 1, "镇江嘉创", 1, "50000");
        ensureUser("selfgen_sup_nosid", "自单闸身份链断", SMOKE_PASSWORD);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = 'selfgen_sup_nosid' and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """);
        String broken = loginSession("selfgen_sup_nosid", SMOKE_PASSWORD);
        ResponseEntity<String> resp = rest.exchange("/api/settle/bill-generate", HttpMethod.POST,
                new HttpEntity<>(Map.of("sup", "S-9102", "acct", "4402****9102"), cookieHeader(broken)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("STL-0027");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill", Integer.class)).isEqualTo(0);
    }

    @Test
    void acctRequiredAndMustBelongToSupplier() {
        insertSup(9101, "自单闸供应商A", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "自单闸供应商B", "李四", "4402****9102");
        insertProject(9101, "PRJ-Q1", "自单闸项目");
        insertApply(9301, "SA-2607-901", 9101, "自单闸供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        // 缺 acct → STL-0039, 一张单都不落
        assertThat(code(supPost("/api/settle/bill-generate", Map.of("sup", "S-9101")))).isEqualTo("STL-0039");
        // 别家账号字面 → STL-0039 (归属闸, 不回落首账户)
        assertThat(code(supPost("/api/settle/bill-generate",
                Map.of("sup", "S-9101", "acct", "4402****9102")))).isEqualTo("STL-0039");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill", Integer.class)).isEqualTo(0);
        // 本供应商账号 → OK, 快照落所选
        String ok = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select bank_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("工商银行桩分行");
        assertThat(jdbc.queryForObject(
                "select account_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("4402****9101");
    }

    @Test
    void secondaryAccountBindableWithStableIdAndFullSnapshot() {
        insertSup(9101, "自单闸供应商A", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "自单闸项目");
        insertApply(9301, "SA-2607-901", 9101, "自单闸供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        // 第二账户直入 sup_bank_account，成单时绑定真实主键并快照四要素
        jdbc.update("""
                insert into sup_bank_account (supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, deleted)
                values (9101, '招商银行桩分行', '308584000013', '7712****9101', '异名户主甲', false, false)
                """);
        Long secondId = jdbc.queryForObject(
                "select id from sup_bank_account where supplier_id = 9101 and account_no_enc = '7712****9101'",
                Long.class);
        String ok = supPost("/api/settle/bill-generate", Map.of(
                "sup", "S-9101",
                "groupAccounts", java.util.List.of(Map.of(
                        "payMonth", "2026-07",
                        "payer", "镇江嘉创",
                        "accountId", secondId))));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select account_id from settle_bill where code = 'SB-2607-S9101'", Long.class)).isEqualTo(secondId);
        assertThat(jdbc.queryForObject(
                "select bank_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("招商银行桩分行");
        assertThat(jdbc.queryForObject(
                "select branch_no_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("308584000013");
        assertThat(jdbc.queryForObject(
                "select account_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("7712****9101");
        assertThat(jdbc.queryForObject(
                "select account_holder_snapshot from settle_bill where code = 'SB-2607-S9101'", String.class))
                .isEqualTo("异名户主甲");
    }

    @Test
    @SuppressWarnings("unchecked")
    void groupsIndependentlySelectAgreementAndKeepTheirSnapshots() {
        insertSup(9101, "自单闸供应商A", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "自单闸项目");
        insertApply(9301, "SA-2607-901", 9101, "自单闸供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        insertApply(9302, "SA-2608-902", 9101, "自单闸供应商A", 9101, "2026-08", 5, 1, "镇江嘉创", 1, "200000");
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (9101, 'HT-SECOND', DATE '2025-02-03', false)
                """);
        Long firstId = frameworkAgreementId("HT-9101");
        Long secondId = frameworkAgreementId("HT-SECOND");
        String out = generateWithGroups(List.of(group("2026-07", firstId), group("2026-08", secondId)));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(out).read("$.data.created", List.class);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("payMonth", "2026-08").containsEntry("agreementNo", "HT-SECOND")
                .containsEntry("agreementSignedOn", "2025-02-03").containsEntry("agreementDateSource", "AT_GENERATION");
        assertThat(rows.get(1)).containsEntry("payMonth", "2026-07").containsEntry("agreementNo", "HT-9101")
                .containsEntry("agreementSignedOn", "2025-01-01");
        assertThat(jdbc.queryForObject(
                "select agreement_id from settle_bill where code = 'SB-2608-S9101'", Long.class)).isEqualTo(secondId);
    }

    @Test
    void missingAmbiguousOrForeignAgreementSelectionRejectsEntireBatch() {
        insertSup(9101, "自单闸供应商A", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "自单闸供应商B", "李四", "4402****9102");
        insertProject(9101, "PRJ-Q1", "自单闸项目");
        insertApply(9301, "SA-2607-901", 9101, "自单闸供应商A", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        insertApply(9302, "SA-2608-902", 9101, "自单闸供应商A", 9101, "2026-08", 5, 1, "镇江嘉创", 1, "200000");
        Long firstId = frameworkAgreementId("HT-9101");
        Long foreignId = frameworkAgreementId("HT-9102");

        assertThat(code(generateWithGroups(List.of(group("2026-07", firstId))))).isEqualTo("STL-0079");
        assertThat(code(generateWithGroups(List.of(group("2026-07", firstId), group("2026-08", foreignId)))))
                .isEqualTo("STL-0079");
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (9101, 'HT-SECOND', DATE '2025-02-03', false)
                """);
        assertThat(code(supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"))))
                .isEqualTo("STL-0079");
        assertThat(jdbc.queryForObject("select count(*) from settle_bill", Integer.class)).isZero();
    }

    private Long frameworkAgreementId(String number) {
        return jdbc.queryForObject("select id from sup_framework_agreement where agreement_no = ?", Long.class, number);
    }

    private String generateWithGroups(List<Map<String, Object>> groups) {
        return supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "groupAccounts", groups));
    }

    private static Map<String, Object> group(String month, Long agreementId) {
        return Map.of("payMonth", month, "payer", "镇江嘉创", "accountId", 9101L, "agreementId", agreementId);
    }

}

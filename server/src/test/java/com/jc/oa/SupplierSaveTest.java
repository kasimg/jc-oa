package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商务维护测试 (D-sup 契约 §2 /save) —— 全量覆盖 (contacts/accounts 整体重写)、
 * 逐字段 diff 留痕 (field=中文 label)、企业必填 SUP-0004、联系人/账户规则 SUP-0006、
 * A10 清空回读。
 */
public class SupplierSaveTest extends SupplierTestSupport {

    @Test
    void saveRewritesMainAndContactsAndAccountsWithDiffLogs() {
        insertSupplier(910, "维护档甲", 0);
        insertContact(910, "旧联系人", "13711110001", 1);
        String body = post("/api/supplier/save", profileBody("S-0910", "维护档甲·改名"));
        Map<String, Object> row = read(body, "$.data", Map.class);
        assertThat(row).containsEntry("name", "维护档甲·改名").containsEntry("type", "企业")
                .containsEntry("legal", "法人甲").containsEntry("usci", "91350211MA09100000")
                .containsEntry("licenseExp", "2030-12-31");
        // contacts 整体重写: 旧行消失, 新两行 (主对接人恰一)
        List<?> contacts = (List<?>) row.get("contacts");
        assertThat(contacts).hasSize(2);
        assertThat((Map<String, Object>) contacts.get(0)).containsEntry("name", "联系人一")
                .containsEntry("role", "主对接人").containsEntry("main", true);
        // accounts 首条进关系表
        List<?> accounts = (List<?>) row.get("accounts");
        assertThat(accounts).hasSize(1);
        assertThat((Map<String, Object>) accounts.get(0)).containsEntry("bank", "招商银行")
                .containsEntry("holder", "维护档甲·改名");
        // 逐字段 diff 留痕 (name 改动至少一条; label=中文)
        List<?> logs = (List<?>) row.get("logs");
        assertThat(logs).isNotEmpty();
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("who", SMOKE_NAME);
        assertThat(logs.stream().anyMatch(l -> "供应商名称".equals(((Map<String, Object>) l).get("field"))))
                .as("name 改动应有留痕行").isTrue();
    }

    @Test
    void saveRejectsCompanyRequiredWithSup0004() {
        insertSupplier(911, "维护档乙", 0);
        Map<String, Object> body = profileBody("S-0911", "维护档乙");
        body.remove("usci");
        assertThat(code(post("/api/supplier/save", body))).isEqualTo("SUP-0004");
    }

    @Test
    void saveRejectsContactRulesWithSup0006() {
        insertSupplier(912, "维护档丙", 0);
        // 无主对接人 → SUP-0006
        Map<String, Object> noMain = profileBody("S-0912", "维护档丙");
        ((List<?>) noMain.get("contacts")).stream()
                .forEach(c -> ((Map<String, Object>) c).put("role", "普通"));
        assertThat(code(post("/api/supplier/save", noMain))).isEqualTo("SUP-0006");
        // 联系人缺 phone → SUP-0006
        Map<String, Object> noPhone = profileBody("S-0912", "维护档丙");
        ((List<?>) noPhone.get("contacts")).stream()
                .forEach(c -> ((Map<String, Object>) c).put("phone", ""));
        assertThat(code(post("/api/supplier/save", noPhone))).isEqualTo("SUP-0006");
        // 账户缺 acct → SUP-0006
        Map<String, Object> noAcct = profileBody("S-0912", "维护档丙");
        ((List<?>) noAcct.get("accounts")).forEach(a -> ((Map<String, Object>) a).put("acct", ""));
        assertThat(code(post("/api/supplier/save", noAcct))).isEqualTo("SUP-0006");
    }

    @Test
    void saveClearingFieldsReadsBackEmptyA10() {
        insertSupplier(913, "清空档丁", 0);
        post("/api/supplier/save", profileBody("S-0913", "清空档丁"));
        // A10: 清空 → 空串回读 (落库归一 "", 不是字符串 "null")
        Map<String, Object> body = profileBody("S-0913", "清空档丁");
        body.put("cat", "");
        Map<String, Object> row = read(post("/api/supplier/save", body), "$.data", Map.class);
        assertThat(row).containsEntry("cat", "");
        // ADR 0020: 主站直改不允许携带协议字段
        body.put("agreementNo", "");
        assertThat(code(post("/api/supplier/save", body))).isEqualTo("SUP-0037");
    }

    @Test
    void saveContactChangesLeavePerContactLogs() {
        // EP1 (2026-10-16): /save 直改联系人也走逐字段 diff —— 增/删 = 每人一行汇总留痕, 旧「N 位」条数行废除
        insertSupplier(914, "维护档戊", 0);
        insertContact(914, "旧联系人", "13711110002", 1);
        Map<String, Object> row = read(post("/api/supplier/save", profileBody("S-0914", "维护档戊")),
                "$.data", Map.class);
        List<?> logs = (List<?>) row.get("logs");
        assertThat(logs.stream().anyMatch(l -> {
            Map<String, Object> m = (Map<String, Object>) l;
            return "联系人 · 旧联系人".equals(m.get("field"))
                    && "旧联系人 13711110002 · 主对接人".equals(m.get("from")) && "—".equals(m.get("to"));
        })).as("删联系人应有一行汇总留痕").isTrue();
        assertThat(logs.stream().anyMatch(l -> {
            Map<String, Object> m = (Map<String, Object>) l;
            return "联系人 · 联系人一".equals(m.get("field"))
                    && "—".equals(m.get("from")) && "联系人一 13800000914 · 主对接人".equals(m.get("to"));
        })).as("增联系人应有一行汇总留痕").isTrue();
        // 改内容 = 逐字段一行: 第二次 save 只动联系人一的邮箱
        Map<String, Object> body = profileBody("S-0914", "维护档戊");
        ((Map<String, Object>) ((List<?>) body.get("contacts")).get(0)).put("email", "yi@jc.dev");
        Map<String, Object> after = read(post("/api/supplier/save", body), "$.data", Map.class);
        assertThat(((List<?>) after.get("logs")).stream().anyMatch(
                l -> "联系人 · 联系人一 · 邮箱".equals(((Map<String, Object>) l).get("field"))))
                .as("改邮箱应有逐字段留痕行").isTrue();
    }
}

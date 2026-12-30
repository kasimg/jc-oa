package com.jc.oa;

import com.jc.oa.supplier.dto.SuppliersReadResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商读契约测试 (D-sup 契约 §1) —— bootstrap suppliers 键逐键:
 * 待完善态归一 "" (type/revShare/taxRate)、附件六分组 kind 归一 + 字节→KB、
 * accounts 关系表首条+载体溢出、logs 读侧倒序 + who 反查昵称、排序主档 id ASC。
 * 数据用 jdbc/mapper 直插造确定性档。
 */
public class SupplierReadTest extends SupplierTestSupport {


    @Test
    void readShellsDeclareExactlyOneSuppliersKey() {
        // B9b: 键集声明读壳注解 (原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(SuppliersReadResult.class)).containsExactly("suppliers");
        assertThat(rows("suppliers")).isInstanceOf(List.class);
    }

    @Test
    void enabledRowKeepsCaptureShapeWithNestedSections() {
        insertSupplier(901, "读形状企业甲", 0);
        insertContact(901, "护甲", "13890000001", 1);
        insertContact(901, "备乙", "13890000002", 2);
        insertLog(901, "创建", "—", "新增供应商", "2026-09-17 10:12:01");

        Map<String, Object> row = supplierRow("S-0901");
        assertThat(row).containsEntry("id", "S-0901").containsEntry("name", "读形状企业甲")
                .containsEntry("status", "启用").containsEntry("type", "企业")
                .containsEntry("cat", "数据标注").containsEntry("legal", "法人甲")
                .containsEntry("revShare", "30%").containsEntry("taxRate", "6%")
                .containsEntry("people", 5).containsEntry("overseas", false)
                .containsEntry("special", true).containsEntry("agreement", true);
        assertThat((String) row.get("createdAt")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        // 嵌套段全存在且形状正确
        assertThat((List<?>) row.get("contacts")).hasSize(2);
        assertThat((List<?>) row.get("accounts")).isEmpty();
        assertThat((List<?>) row.get("exp")).isEmpty();
        assertThat((List<?>) row.get("changeReqs")).isEmpty();
        assertThat((List<?>) row.get("logs")).hasSize(1);
        for (String group : new String[] {"bases", "licenseFiles", "legalIdFrontFiles",
                "legalIdBackFiles", "creditFiles", "taxFiles", "otherFiles"}) {
            assertThat(row.get(group)).isEqualTo(List.of());
        }
    }

    @Test
    void expMarksWanUnitAndYuanConversion() {
        insertSupplier(904, "业绩单位档丁", 0);
        jdbc.update("""
                insert into sup_exp (supplier_id, name, party, intro, scale, amount_wan, sort_no,
                    created_at, updated_at, deleted)
                values (904, '一期', 'C1', '说明', '500 万', 1.50, 0, now(), now(), false)
                """);
        Map<String, Object> row = supplierRow("S-0904");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> exp = (List<Map<String, Object>>) row.get("exp");
        assertThat(exp).hasSize(1);
        assertThat(exp.get(0)).containsEntry("amount", 1.5).containsEntry("unit", "万元");
        assertThat(com.jc.oa.common.base.OaMoneyUtils.wanToYuan(new java.math.BigDecimal("1.50")))
                .isEqualByComparingTo("15000.00");
    }

    @Test
    void pendingRowNormalizesTypeAndPctAndVatToEmpty() {
        insertSupplier(902, "待完善档乙", 2);
        Map<String, Object> row = supplierRow("S-0902");
        // 契约 §1: status=2 待供应商完善 → type/revShare/taxRate 归一 "" (空壳占位值不外泄)
        assertThat(row).containsEntry("status", "待供应商完善")
                .containsEntry("type", "").containsEntry("revShare", "").containsEntry("taxRate", "");
    }

    @Test
    void fileGroupsNormalizeKindAndBytesToKB() {
        insertSupplier(903, "附件档丙", 0);
        jdbc.update("""
                insert into sup_file (supplier_id, kind, name, size, path, uploaded_by)
                values (?, 'base', '刘1.jpg', 65536000, 'supplier/202610/aaaaaaaaaaaa_刘1.jpg', 'seed'),
                       (?, 'license', '执照.pdf', 2048, null, 'seed'),
                       (?, 'tax', '完税.xlsx', 0, 'supplier/202610/bbbbbbbbbbbb_完税.xlsx', 'seed'),
                       (?, '未知kind', '脏.xlsx', 10, null, 'seed')
                """, 903L, 903L, 903L, 903L);
        Map<String, Object> row = supplierRow("S-0903");
        // 字节→KB: 65536000/1024=64000 (mock 对齐); 未知 kind 脏数据忽略
        // path (V34 批2·1/L11): 有值直出, 历史行 NULL → 空串
        assertThat(row.get("bases")).isEqualTo(List.of(Map.of("name", "刘1.jpg", "size", 64000,
                "path", "supplier/202610/aaaaaaaaaaaa_刘1.jpg")));
        assertThat(row.get("licenseFiles")).isEqualTo(List.of(Map.of("name", "执照.pdf", "size", 2, "path", "")));
        assertThat(row.get("taxFiles")).isEqualTo(List.of(Map.of("name", "完税.xlsx", "size", 0,
                "path", "supplier/202610/bbbbbbbbbbbb_完税.xlsx")));
        assertThat((List<?>) row.get("otherFiles")).isEmpty();
    }

    @Test
    void accountsReturnMultipleRelationRowsWithRemarkAndBoundBills() {
        insertSupplier(904, "账户档丁", 0);
        jdbc.update("""
                insert into sup_bank_account (supplier_id, bank_name, branch_no, account_no_enc, account_name, is_default, remark)
                values (?, '招商银行', '564564560013', '4564645654', '规范化鼓风机', true, '基本户'),
                       (?, '工商银行', '102100000099', '622200000088', '溢出户', false, '备用专户')
                """, 904L, 904L);
        List<Map<String, Object>> accounts = (List<Map<String, Object>>) supplierRow("S-0904").get("accounts");
        assertThat(accounts).hasSize(2);
        assertThat(accounts.get(0))
                .containsEntry("bank", "招商银行")
                .containsEntry("bankNo", "564564560013")
                .containsEntry("acct", "4564645654")
                .containsEntry("holder", "规范化鼓风机")
                .containsEntry("def", true)
                .containsEntry("remark", "基本户")
                .containsEntry("boundBills", List.of());
        assertThat(accounts.get(1))
                .containsEntry("bank", "工商银行")
                .containsEntry("bankNo", "102100000099")
                .containsEntry("acct", "622200000088")
                .containsEntry("holder", "溢出户")
                .containsEntry("def", false)
                .containsEntry("remark", "备用专户")
                .containsEntry("boundBills", List.of());
        assertThat(accounts.get(0).get("id")).isNotNull();
        assertThat(accounts.get(1).get("id")).isNotNull();
    }

    @Test
    void logsDescendByIdAndResolveWhoFromNickname() {
        insertSupplier(905, "留痕档戊", 0);
        insertLog(905, "创建", "—", "新增供应商", "2026-09-01 09:00:00");
        insertLog(905, "状态", "启用", "停用", "2026-09-02 09:00:00");
        List<?> logs = (List<?>) supplierRow("S-0905").get("logs");
        // A8: 读侧倒序 (详情页变更日志顶新); who=created_by 反查冒烟账号昵称
        assertThat(logs).hasSize(2);
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "状态")
                .containsEntry("from", "启用").containsEntry("to", "停用")
                .containsEntry("who", SMOKE_NAME).containsEntry("at", "2026-09-02 09:00:00");
        assertThat((Map<String, Object>) logs.get(1)).containsEntry("field", "创建");
    }

    @Test
    void suppliersSortByNewestFirst() {
        insertSupplier(906, "排序档己", 0);
        insertSupplier(907, "排序档庚", 0);
        List<?> ids = ((List<?>) rows("suppliers")).stream()
                .map(r -> ((Map<?, ?>) r).get("id")).toList();
        // 批次6.5 裁决: 业务单据表统一创建时间倒序 → 后插的 907 在前
        int first = ids.indexOf("S-0906");
        int second = ids.indexOf("S-0907");
        assertThat(second).isLessThan(first);
    }
}

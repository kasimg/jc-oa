package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ticket 10 集成测试:
 * 1) 基地支出分类字典 (预设 8 项不含自营工资、已引用只停用不物理删除、历史保留原值)
 * 2) 固定审批表 2140「基地支出申请表」(可配置审批链、提交全快照、终审幂等入账、驳回/撤销不入账、整单冻结、复制原单重提)
 * 3) 仅备案直录 (权限 3 + 基地范围隔离、留痕修改/软作废、备案金额单列不进需付款口径)
 * 4) 历史/在途 2100 报销即使带旧 base_id 也不计入基地支出
 */
class BaseOperatingExpenseTest extends BaseOperatingExpenseTestSupport {

    @Test
    @DisplayName("分类字典: 预设10项含自营/常规工资支出(V495); 禁止手建自营工资; 已引用禁物理删只停用, 历史保留原分类")
    void categoryDictionary_presetEight_andProtectReferencedFromDelete() {
        List<Map<String, Object>> cats = rows(fetchAs(CAT_LIST, opACookie));
        assertThat(cats).extracting(r -> String.valueOf(r.get("name")))
                .containsExactly("自营工资支出", "常规工资支出", "社保费用", "人力服务费",
                        "办公消耗品", "水电费", "房租", "其他", "税费", "技术服务费")
                .doesNotContain("自营工资");
        assertThat(code(postAs(opACookie, CAT_SAVE, Map.of("name", "自营工资", "sortNum", 90))))
                .isEqualTo("BASEOP-1012");
        assertThat(statusOf(viewACookie, CAT_SAVE, Map.of("name", "差旅杂费", "sortNum", 90)))
                .isEqualTo(403);

        long tempId = extractId(postAs(opACookie, CAT_SAVE, Map.of("name", "临时杂费", "sortNum", 90)));
        assertThat(code(postAs(opACookie, CAT_DELETE, Map.of("id", tempId)))).isEqualTo("OK");

        verifyReferencedCategoryDisableAndSnapshot();
    }

    private void verifyReferencedCategoryDisableAndSnapshot() {
        long usedId = extractId(postAs(opACookie, CAT_SAVE, Map.of("name", "物流费", "sortNum", 95)));
        long expId = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", usedId, "amount", "320.50",
                "occurredOn", "2026-11-10", "reason", "物料寄送")));
        assertThat(code(postAs(opACookie, CAT_DELETE, Map.of("id", usedId)))).isEqualTo("BASEOP-1013");
        assertThat(code(postAs(opACookie, CAT_TOGGLE, Map.of("id", usedId, "enabled", false)))).isEqualTo("OK");
        assertThat(code(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", usedId, "amount", "100.00",
                "occurredOn", "2026-11-11", "reason", "再次使用")))).isEqualTo("BASEOP-1014");

        String detailJson = fetchAs(EXP_DETAIL + "?id=" + expId, viewACookie);
        assertThat(code(detailJson)).isEqualTo("OK");
        assertThat((String) JsonPath.parse(detailJson).read("$.data.rows[0].categoryName")).isEqualTo("物流费");
    }

    @Test
    @DisplayName("固定审批表 2140: 可配置审批链、终审幂等入账、驳回/撤销不入账、终审冻结与复制原单重提")
    void approvalForm2140_configurableChain_idempotentWriteback_freezeAndCopyResubmit() {
        Long customTypeId = expJdbc.queryForObject(
                "select id from hros_approval_custom_type where form_type = ? and deleted = false",
                Long.class, FORM_TYPE);
        assertThat(postAs(adminCookie, "/api/approval/customtype/delete", Map.of("id", String.valueOf(customTypeId))))
                .contains("系统预设组件不可删除");
        configureAmountBranchFlowDef();
        verifyApprovalScopeAndCancelPaths();
        long okFormId = verifyTwoStageApprovalAndIdempotency();
        verifyFrozenSnapshotAndCopyResubmit(okFormId);
    }

    private void verifyApprovalScopeAndCancelPaths() {
        assertThat(code(submitExpenseApproval(opACookie, enabledBaseB, "房租", "500.00",
                "2026-11-05", "", "跨基地尝试", "嘉创科技", "房东甲", "建行", "62220001", "2026-11-15")))
                .isEqualTo("BASEOP-1001");
        assertThat(code(submitExpenseApproval(opACookie, disabledBaseC, "房租", "500.00",
                "2026-11-05", "", "未启用基地", "嘉创科技", "房东甲", "建行", "62220001", "2026-11-15")))
                .isEqualTo("BASEOP-1002");

        long undoFormId = extractFormId(submitExpenseApproval(opACookie, enabledBaseA, "水电费", "300.00",
                "2026-11-06", "", "待撤销单", "嘉创科技", "供电局", "工行", "62220002", ""));
        assertThat(code(postAs(opACookie, UNDO_PATH, Map.of("id", String.valueOf(undoFormId), "reason", "取消"))))
                .isEqualTo("OK");
        assertThat(ledgerCountByForm(undoFormId)).isZero();

        long rejFormId = extractFormId(submitExpenseApproval(opACookie, enabledBaseA, "水电费", "400.00",
                "2026-11-07", "", "待驳回单", "嘉创科技", "自来水公司", "工行", "62220003", ""));
        assertThat(code(postAs(approver1Cookie, REJECT_PATH,
                Map.of("id", String.valueOf(rejFormId), "comment", "金额有误")))).isEqualTo("OK");
        assertThat(ledgerCountByForm(rejFormId)).isZero();
    }

    private long verifyTwoStageApprovalAndIdempotency() {
        long okFormId = extractFormId(submitExpenseApproval(opACookie, enabledBaseA, "房租", "12345.67",
                "2026-11-08", "", "11月场地房租", "镇江嘉创", "园区物业", "招商银行", "621488889999", "2026-11-20"));
        assertThat(code(postAs(approver1Cookie, APPROVE_PATH, Map.of("id", String.valueOf(okFormId))))).isEqualTo("OK");
        assertThat(ledgerCountByForm(okFormId)).isZero();
        assertThat(code(postAs(approver2Cookie, APPROVE_PATH, Map.of("id", String.valueOf(okFormId))))).isEqualTo("OK");
        assertThat(ledgerCountByForm(okFormId)).isEqualTo(1);

        String formExt = expJdbc.queryForObject(
                "select ext::text from hros_approval_form where id = ?", String.class, okFormId);
        Long applicantId = expJdbc.queryForObject(
                "select applicant_user_id from hros_approval_form where id = ?", Long.class, okFormId);
        writebackNotifier.onApproved(new ApprovalApprovedInput(
                okFormId, FORM_TYPE, applicantId, null, null, null, null, null, null, formExt, "甲基地经办人"));
        assertThat(ledgerCountByForm(okFormId)).isEqualTo(1);
        return okFormId;
    }

    private void verifyFrozenSnapshotAndCopyResubmit(long okFormId) {
        List<Map<String, Object>> expRows = rows(fetchAs(EXP_LIST + "?baseId=" + enabledBaseA, viewACookie));
        assertThat(expRows).hasSize(1);
        Map<String, Object> exp = expRows.get(0);
        long expId = Long.parseLong(String.valueOf(exp.get("id")));
        assertThat(String.valueOf(exp.get("attributionMonth"))).isEqualTo("2026-11");
        assertThat(String.valueOf(exp.get("amount"))).isEqualTo("12345.67");
        assertThat(Boolean.parseBoolean(String.valueOf(exp.get("needPayment")))).isTrue();
        assertThat(String.valueOf(exp.get("payerEntity"))).isEqualTo("镇江嘉创");
        assertThat(String.valueOf(exp.get("payeeName"))).isEqualTo("园区物业");
        assertThat(String.valueOf(exp.get("payeeBank"))).isEqualTo("招商银行");
        assertThat(String.valueOf(exp.get("payeeAccount"))).isEqualTo("621488889999");
        assertThat(String.valueOf(exp.get("expectedPayDate"))).isEqualTo("2026-11-20");
        assertThat(okFormId).isPositive();

        assertThat(code(postAs(opACookie, FILING_UPDATE, Map.of(
                "id", expId, "categoryId", exp.get("categoryId"), "amount", "999.00",
                "occurredOn", "2026-11-08", "attributionMonth", "2026-12", "reason", "篡改"))))
                .isEqualTo("BASEOP-1018");
        assertThat(code(postAs(opACookie, FILING_VOID, Map.of("id", expId, "reason", "经办人作废"))))
                .isEqualTo("BASEOP-1021");

        long copyFormId = extractFormId(submitExpenseApproval(opACookie, enabledBaseA, "房租", "800.00",
                "2026-11-08", "2026-12", "更正重提12月房租", "镇江嘉创", "园区物业", "招商银行",
                "621488880000", "2026-12-05"));
        assertThat(code(postAs(approver1Cookie, APPROVE_PATH, Map.of("id", String.valueOf(copyFormId))))).isEqualTo("OK");
        assertThat(ledgerCountByForm(copyFormId)).isEqualTo(1);
    }

    @Test
    @DisplayName("仅备案直录: 权限3+范围校验、留痕修改与软作废、金额单列隔离且不计入2100报销旧base_id")
    void filingOnly_auditModifyAndSoftVoid_segregatedFromPayableAnd2100Reim() {
        assertThat(statusOf(viewACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", firstCategoryId(), "amount", "500.00",
                "occurredOn", "2026-11-12", "reason", "越权"))).isEqualTo(403);
        assertThat(code(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseB, "categoryId", firstCategoryId(), "amount", "500.00",
                "occurredOn", "2026-11-12", "reason", "跨基地")))).isEqualTo("BASEOP-1001");

        long filingId = createSampleFilingAndOldReim();
        verifyFilingModifyAndTotals(filingId);
        verifyFilingSoftVoidAndLogs(filingId);
    }

    private long createSampleFilingAndOldReim() {
        long filingId = extractId(postAs(opACookie, FILING_CREATE, Map.of(
                "baseId", enabledBaseA, "categoryId", firstCategoryId(), "amount", "3000",
                "occurredOn", "2026-11-12", "reason", "已付电费备案",
                "attachments", List.of(Map.of("name", "电费回单.pdf", "size", 120,
                        "type", "application/pdf", "path", "baseop/receipt.pdf")))));
        expJdbc.update("""
                insert into reim_reimbursement (code, user_id, person_name, amount, reason, fee_type,
                    state, invoice_count, inv_files, base_id, occurred_on, attribution_month)
                values ('BXM-OLD-BASE1', ?, '历史报销人', 9999.00, '旧差旅', 2, 2, 0, '[]'::jsonb, ?,
                    date '2026-11-10', '2026-11')
                """, approver1Id, enabledBaseA);
        return filingId;
    }

    private void verifyFilingModifyAndTotals(long filingId) {
        assertThat(code(postAs(opACookie, FILING_UPDATE, Map.of(
                "id", filingId, "categoryId", firstCategoryId(), "amount", "3500.25",
                "occurredOn", "2026-11-12", "attributionMonth", "2026-12",
                "reason", "电费金额核对更正", "editReason", "补录滞纳金")))).isEqualTo("OK");

        String listJson = fetchAs(EXP_LIST + "?baseId=" + enabledBaseA, viewACookie);
        assertThat(code(listJson)).isEqualTo("OK");
        List<Map<String, Object>> expRows = rows(listJson);
        assertThat(expRows).hasSize(1);
        assertThat(Boolean.parseBoolean(String.valueOf(expRows.get(0).get("needPayment")))).isFalse();
        assertThat(String.valueOf(expRows.get(0).get("amount"))).isEqualTo("3500.25");
        assertThat((String) JsonPath.parse(listJson).read("$.data.payableTotal")).isEqualTo("0.00");
        assertThat((String) JsonPath.parse(listJson).read("$.data.filingTotal")).isEqualTo("3500.25");
    }

    private void verifyFilingSoftVoidAndLogs(long filingId) {
        assertThat(code(postAs(opACookie, FILING_VOID, Map.of("id", filingId, "reason", " "))))
                .isEqualTo("BASEOP-1020");
        assertThat(code(postAs(opACookie, FILING_VOID, Map.of("id", filingId, "reason", "重复登记"))))
                .isEqualTo("OK");
        assertThat(code(postAs(opACookie, FILING_VOID, Map.of("id", filingId, "reason", "重复"))))
                .isEqualTo("BASEOP-1019");

        String detailJson = fetchAs(EXP_DETAIL + "?id=" + filingId, viewACookie);
        List<Map<String, Object>> logs = JsonPath.parse(detailJson).read("$.data.rows[0].logs");
        assertThat(logs).extracting(l -> String.valueOf(l.get("action")))
                .containsExactly("CREATE", "UPDATE", "VOID");

        String afterVoidList = fetchAs(EXP_LIST + "?baseId=" + enabledBaseA, viewACookie);
        assertThat((String) JsonPath.parse(afterVoidList).read("$.data.filingTotal")).isEqualTo("0.00");
    }

    private int ledgerCountByForm(long formId) {
        Integer count = expJdbc.queryForObject(
                "select count(*) from base_operating_expense where approval_form_id = ?",
                Integer.class, formId);
        return count == null ? 0 : count;
    }
}

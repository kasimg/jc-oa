package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算读契约测试 (D-settle 契约 §1) —— bootstrap 四键逐键:
 * applies id=code 直出/sup=S-00xx (D-sup 口径)/proj=code 反查/state 中文/steps 时间正序
 * role 由 node 现算/lines 待定价 price·amount 出 ""/stage schema 无列落 "";
 * bills month=periods 首月/costAt DATE→"" 归一/costNode 编码反查/JSONB 直出;
 * urgeLogs channel = join " / "。排序: applies code DESC / bills genAt DESC / urgeLogs at DESC。
 */
public class SettleQueryTest extends SettleTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void applyRowKeepsContractShapePerKey() {
        insertSup(9101, "读测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "读测项目");
        insertApply(9301, "SA-2607-001", 9101, "读测供应商", 9101, "2026-07", 5, 2,
                "镇江嘉创", 3, "148800");
        insertLine(9301, "内容审核", "条", "186000", "0.8", "148800", "0");
        insertLine(9301, "违规归类", "条", "42000", null, "0", "-400");
        insertStep(9301, "PM 提交", 1, "沈枭雄", "7 月结算", "2026-07-31 18:20:00");
        insertStep(9301, "商务审批", 3, "林川", "口径不符", "2026-08-01 09:10:00");
        insertStep(9301, "商务审批", 2, "林川", "", "2026-08-02 09:10:00");

        Map<String, Object> row = applyRow("SA-2607-001");
        assertThat(row).containsEntry("id", "SA-2607-001").containsEntry("sup", "S-9101")
                .containsEntry("proj", "PRJ-Q1").containsEntry("month", "2026-07")
                .containsEntry("payMonth", "2026-07").containsEntry("payer", "镇江嘉创")
                .containsEntry("way", "月中月末各半").containsEntry("state", "已结算")
                .containsEntry("ver", 2).containsEntry("pm", SMOKE_NAME);
        // at = minute 精度留痕 (mock 全域 yyyy-MM-dd HH:mm)
        assertThat((String) row.get("at")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        // V309: 申请附件键 (历史行 attach_files 默认 [] → 空表)
        assertThat(row).containsEntry("attachments", List.of());
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps).hasSize(3);
        // 时间正序 (契约 §1); role 由 node 现算 (表无 role 列); ok = action != 3
        assertThat(steps.get(0)).containsEntry("node", "PM 提交").containsEntry("ok", true)
                .containsEntry("who", "沈枭雄").containsEntry("role", "项目经理")
                .containsEntry("note", "7 月结算");
        assertThat(steps.get(1)).containsEntry("ok", false).containsEntry("role", "商务专员")
                .containsEntry("note", "口径不符");
        assertThat(steps.get(2)).containsEntry("ok", true).containsEntry("note", "");
        List<Map<String, Object>> lines = (List<Map<String, Object>>) row.get("lines");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).containsEntry("type", "内容审核").containsEntry("unit", "条")
                .containsEntry("qty", "186000").containsEntry("price", "0.8")
                .containsEntry("amount", "148800.00").containsEntry("bonus", "0.00");
        // 待定价行: price null → price/amount 出 "" (契约 §1); stage schema 无列落 ""
        assertThat(lines.get(1)).containsEntry("price", "").containsEntry("amount", "")
                .containsEntry("bonus", "-400.00").containsEntry("stage", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void nullableNormalizeAndSortByCodeDesc() {
        insertSup(9101, "读测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "读测项目");
        insertApply(9302, "SA-2608-002", 9101, "读测供应商", 9101, "2026-08", 0, 1, "", 3, "0");
        insertApply(9303, "SA-2607-001", 9101, "读测供应商", 9101, "2026-07", 1, 1, "毕节嘉创", 1, "0");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("SA-2608-002", "SA-2607-001");
        Map<String, Object> draft = rows.get(0);
        // A10: 可空文本读侧归一 "" (草稿 payer 空/无 steps/无 lines)
        assertThat(draft).containsEntry("payer", "").containsEntry("state", "草稿")
                .containsEntry("ver", 1).containsEntry("note", "").containsEntry("pm", SMOKE_NAME);
        assertThat((List<Object>) draft.get("steps")).isEmpty();
        assertThat((List<Object>) draft.get("lines")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void billAndUrgeRowsKeepShapeAndSort() {
        insertSup(9101, "读测供应商", "张三", "4402****9101");
        insertApply(9301, "SA-2607-001", 9101, "读测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        insertBill(9501, "SB-2606-S9101", 9101, "读测供应商", "2026-06", "165000", "165000", "0", 3,
                "2026-07-15", "E2-4");
        insertBillApply(9501, 9301);
        insertBillLog(9501, "生成结算单", "张云", "聚合 1 张已完成申请", "2026-07-03 10:00:00");

        Map<String, Object> bill = billRow("SB-2606-S9101");
        assertThat(bill).containsEntry("sup", "S-9101").containsEntry("payer", "镇江嘉创")
                .containsEntry("month", "2026-06").containsEntry("payMonth", "2026-06")
                .containsEntry("amount", "165000.00").containsEntry("state", "支付成功")
                .containsEntry("mid", "165000.00").containsEntry("end", "0.00")
                .containsEntry("costAt", "2026-07-15").containsEntry("costNode", "E2-4")
                .containsEntry("genBy", "张云").containsEntry("agreementNo", "")
                .containsEntry("agreementSignedOn", "").containsEntry("agreementDateSource", "")
                .containsEntry("payNote", "").containsEntry("batchNote", "");
        assertThat(bill.get("applies")).isEqualTo(List.of("SA-2607-001"));
        assertThat(bill.get("periods")).isEqualTo(List.of("2026-06"));
        assertThat((List<Object>) bill.get("stampFiles")).isEmpty();
        assertThat((List<Object>) bill.get("payNoteLogs")).isEmpty();
        List<Map<String, Object>> logs = (List<Map<String, Object>>) bill.get("logs");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0)).containsEntry("act", "生成结算单").containsEntry("who", "张云")
                .containsEntry("detail", "聚合 1 张已完成申请");
    }
}

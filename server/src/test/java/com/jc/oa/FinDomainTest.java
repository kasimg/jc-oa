package com.jc.oa;

import com.jc.oa.fin.dto.FinAccountsReadResult;
import com.jc.oa.fin.dto.FinBatchesReadResult;
import com.jc.oa.fin.dto.FinCoAcctsReadResult;
import com.jc.oa.fin.dto.FinCostHookReadResult;
import com.jc.oa.fin.dto.FinCostsReadResult;
import com.jc.oa.fin.dto.FinExpMapReadResult;
import com.jc.oa.fin.dto.FinExpTreeReadResult;
import com.jc.oa.fin.dto.FinFlowsReadResult;
import com.jc.oa.fin.dto.FinRulesReadResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * fin 读契约测试 (D-fin 契约 §1) —— bootstrap 五键逐键 (E4 起本域有写端点, 写侧见 BankWriteTest):
 * costs month/code/amount/source 逐键 + source 值域映射 (5=工资扩展) + period/code 排序;
 * bankAccounts 载体并装 (rule/monthIn/monthOut) + 缺载体归 ''/0/0 + id ASC;
 * bankFlows dir/detailNode/corrected 仅 true 出键/核销态现算/排序 date DESC/matchNote 仅无单据表态出值 (L13);
 * bankRules 六键 id ASC + bankBatches id DESC (rows 载体缺行归 0);
 * 数据用 jdbc 直插造确定性档 (9100+ 段)。原「seed 幂等重放 40/7/15/7/0 (契约 §4)」验收随
 * 存量债刀 (2026-10-22) 摘除 —— 被钉的 db/seed/fin.sql 未随骨架拷入沙箱, 见方法删除处注释。
 */
public class FinDomainTest extends FinTestSupport {

    @Test
    void readShellsDeclareNineKeys() {
        // E4 起五键 (原站 bootstrap-keys.json 里 bankRules/bankBatches 两键本就存在 7 / 0),
        // L05 起八键: expTree/expMap/costHook 三键是本仓自建读键 (原站无抓包, 页面此前全在 mock),
        // L07 起九键: coAccounts —— V18 co_account 表首个 Java 消费方 (SRC Java 端只在键清单列名)
        // (B9b: 键集声明读壳注解, 原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(FinCostsReadResult.class,
                FinAccountsReadResult.class, FinFlowsReadResult.class,
                FinRulesReadResult.class, FinBatchesReadResult.class,
                FinExpTreeReadResult.class, FinExpMapReadResult.class,
                FinCostHookReadResult.class, FinCoAcctsReadResult.class))
                .containsExactly(
                        "costs", "bankAccounts", "bankFlows", "bankRules", "bankBatches",
                        "expTree", "expMap", "costHook", "coAccounts");
    }

    @Test
    @SuppressWarnings("unchecked")
    void costRowsKeepShapePerKeyAndSortPeriodCode() {
        insertCost(9301, "2026-07", "E2-4", "165000", 1);
        insertCost(9302, "2026-01", "E1-1", "452000", 5);
        insertCost(9303, "2026-07", "E2-2", "460", 2);
        insertCost(9304, "2026-03", "E3-1", "32000", 3);

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("costs");
        // 排序 (契约 §1): period ASC, code ASC → 2026-01 E1-1 / 2026-03 E3-1 / 2026-07 E2-2 / E2-4
        assertThat(rows).extracting(r -> r.get("month")).containsExactly(
                "2026-01", "2026-03", "2026-07", "2026-07");
        assertThat(rows.get(3)).containsEntry("month", "2026-07").containsEntry("code", "E2-4")
                .containsEntry("source", "结算");
        assertThat(rows.get(2)).containsEntry("code", "E2-2").containsEntry("source", "报销");
        assertThat(rows.get(0)).containsEntry("code", "E1-1").containsEntry("source", "工资");
        assertThat(rows.get(1)).containsEntry("code", "E3-1").containsEntry("source", "补认");
        // 数值口径: 整数金额出 number 整数 (Map 承载, 不落 Double 字段)
        assertThat(rows.get(3).get("amount")).isEqualTo(165000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void bankAccountRowsKeepCarrierShapeAndSortIdAsc() {
        insertAccount(9102, "镇江嘉创", "建设银行", "测建设银行", "1250000.00");
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "3820000.00");
        insertCarrier("bank_account", 9101,
                "{\"rule\":\"镇江-工商银行（csv）\",\"monthIn\":1860000,\"monthOut\":1240000}");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("bankAccounts");
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("BA-9101", "BA-9102");
        Map<String, Object> first = rows.get(0);
        assertThat(first).containsEntry("name", "测工商银行").containsEntry("entity", "镇江嘉创")
                .containsEntry("bank", "工商银行").containsEntry("rule", "镇江-工商银行（csv）");
        assertThat(first.get("monthIn")).isEqualTo(1860000);
        assertThat(first.get("monthOut")).isEqualTo(1240000);
        assertThat(first.get("balance")).isEqualTo(3820000);
        // 缺载体: rule 归 ''、monthIn/monthOut 归 0 (A10 读侧归一)
        Map<String, Object> second = rows.get(1);
        assertThat(second).containsEntry("rule", "").containsEntry("monthIn", 0).containsEntry("monthOut", 0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void bankFlowRowsKeepShapeAndSortDateDesc() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9302, 9101, "2026-07-15", 1, "96000", "Q3 办公室房租", "镇江保利物业", "E3-1", false);
        insertFlow(9303, 9101, "2026-07-18", 1, "320", "跨行汇划手续费", "工商银行", "E4-1", true);
        insertFlow(9301, 9101, "2026-05-06", 2, "8000", "客户回款", "快手科技", null, false);
        insertCarrier("bank_flow", 9302, "{\"source\":\"自动匹配\"}");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("bankFlows");
        // 排序 (契约 §1): trade_date DESC, id DESC
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("BF-9303", "BF-9302", "BF-9301");
        Map<String, Object> corrected = rows.get(0);
        assertThat(corrected).containsEntry("date", "2026-07-18").containsEntry("dir", "支出")
                .containsEntry("summary", "跨行汇划手续费").containsEntry("detailNode", "E4-1")
                .containsEntry("source", "").containsEntry("state", "待核销")
                .containsEntry("payer", "工商银行").containsEntry("account", "测工商银行")
                .containsEntry("proj", "").containsEntry("writeOffTo", "");
        assertThat(corrected.get("corrected")).isEqualTo(true);
        Map<String, Object> carried = rows.get(1);
        assertThat(carried).containsEntry("source", "自动匹配").containsEntry("detailNode", "E3-1");
        assertThat(carried.containsKey("corrected")).as("corrected 仅 true 出键 (可选键照 mock)").isFalse();
        // 收入行 dir 中文 (direction 2)
        assertThat(rows.get(2)).containsEntry("dir", "收入").containsEntry("detailNode", "")
                .containsEntry("source", "").containsEntry("amount", 8000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void writtenOffFlowComputesStateFromLiveMatch() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertProject(9101, "PRJ-QF", "fin 读测项目");
        insertFlow(9304, 9101, "2026-08-08", 1, "214800", "成都云标8月结算款", "成都云标", "E2-4", false);
        insertMatch(9304, 1, "SB-2607-S001",
                "[{\"projectId\":9101,\"projectName\":\"fin 读测项目\",\"amount\":214800}]");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("bankFlows");
        assertThat(rows).hasSize(1);
        // live 核销关系 → 已核销 + doc_code 快照 + alloc 首项项目 code 反查 (契约 §1)
        assertThat(rows.get(0)).containsEntry("state", "已核销").containsEntry("writeOffTo", "SB-2607-S001")
                .containsEntry("proj", "PRJ-QF")
                // B7a Q-C 显示格: projName = alloc 首项 projectId 反查项目名
                .containsEntry("projName", "fin 读测项目")
                // L13/批2·4: 两链 kind 的 note 是匹配依据, 不冒充核销备注 → matchNote 空串
                .containsEntry("matchNote", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void noDocMatchSurfacesNoteAsMatchNote() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9308, 9101, "2026-08-10", 1, "880", "上线探针表态读键档", "国网江苏电力", null, false);
        // kind=3 无单据表态: note 列有值 (L06 起前端表态随 basis 落库), 读侧 matchNote 原样下发
        insertMatch(9308, 3, "", "[]", "与供应商电话核对, 本笔为月末批");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("bankFlows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("state", "已核销").containsEntry("writeOffTo", "")
                .containsEntry("proj", "")
                .containsEntry("matchNote", "与供应商电话核对, 本笔为月末批");
    }

    @Test
    void ruleAndBatchRowsKeepFrontendShape() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertRule(9401, "镇江-工商银行", "工商银行", "镇江嘉创", "测工商银行", "csv", 4, true);
        insertRule(9402, "测停用规则", "工商银行", "镇江嘉创", "测工商银行", "xls", 0, false);
        insertBatch(9501, "IB-2609-001", "测工商银行", "flow.csv", 0);
        insertBatch(9502, "IB-2609-002", "测工商银行", "flow2.csv", 1);
        insertCarrier("bank_pull_batch", 9501, "{\"rows\":47}");

        // bankRules: id ASC, 六键照前端 ParseRule (enabled 恒出布尔)
        List<Map<String, Object>> rules = rows("bankRules");
        List<Map<String, Object>> batches = rows("bankBatches");
        assertThat(rules).extracting(r -> r.get("id")).containsExactly("PR-9401", "PR-9402");
        assertThat(rules.get(0)).containsEntry("name", "镇江-工商银行")
                .containsEntry("format", "csv").containsEntry("account", "测工商银行")
                .containsEntry("headerRows", 4).containsEntry("enabled", true);
        assertThat(rules.get(1)).containsEntry("enabled", false).containsEntry("headerRows", 0);
        // bankBatches: id DESC (新批次在前, 照 mock unshift), id 直接给业务批次号, 状态三态中文
        assertThat(batches).extracting(r -> r.get("id"))
                .containsExactly("IB-2609-002", "IB-2609-001");
        assertThat(batches.get(0)).containsEntry("state", "已落表")
                .containsEntry("account", "测工商银行").containsEntry("file", "flow2.csv")
                .containsEntry("rows", 0);
        assertThat(batches.get(0).get("at")).asString().matches("\\d{4}-\\d{2}-\\d{2}");
        // rows 无 schema 列: 有载体取值, 缺载体归 0 (契约 §5-B 展示字段走载体)
        assertThat(batches.get(1)).containsEntry("state", "待确认").containsEntry("rows", 47);
    }

    // 存量债刀 (2026-10-22) 删除 seedReplayIsIdempotentAndServesSnapshotCounts:
    // 整方法钉的是 jc-oa 域自带 seed db/seed/fin.sql 的重放幂等 + 原站抓包行数/账户名
    // (40/7/15 行、嘉创工商银行、BA-01/BF-015 等), 该 seed 文件未随骨架拷入沙箱
    // (server/README「冒烟与复位」: jc-oa 的 db/seed/ 业务种子目录均未拷), 无对应载体可钉。
}

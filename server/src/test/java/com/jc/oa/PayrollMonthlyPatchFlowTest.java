package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 刀 C-2 覆盖贴片端到端 (2026-11-12; 夹具口径见 PayrollEngineTestSupport):
 * 引擎列覆盖贴片写 / 恢复 / 重算冲销 + 行级留痕三来源 (direct/override/revert) +
 * 整表网格与留痕读面 + 既有闸保持 (锁定拒 SAL-1043); 1b 刀个税列改手填。
 * 贴片语义 = 覆盖计算结果, 不回待计算 (回 1 会被确认闸拦, 微调后直接确认是定案流程);
 * 重算 = 冲销贴片 (触发源记冲销原因), 贴片不参与重算输入。
 */
class PayrollMonthlyPatchFlowTest extends PayrollEngineTestSupport {

    /** 算齐后把工龄工资 (kind 4 引擎列) 改为 patchAmount, 返回响应 */
    private String patchSeniority(long e, String patchAmount) {
        return post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(itemId(SENIORITY)),
                "amount", patchAmount));
    }

    /** 覆盖贴片恢复 (revert-value) */
    private String revert(long e, String itemName) {
        return post("/api/payroll/monthly/revert-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(itemId(itemName))));
    }

    /** 整表网格行 (组×期全量; 行带列值快照含贴片位) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> gridRows(long groupId) {
        String resp = get("/api/payroll/monthly-grid?groupId=" + groupId
                + "&year=" + YEAR + "&month=" + MONTH);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.rows", List.class);
    }

    /** 行级留痕读面 (单×列, 最新在前) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> editLogs(long e, String itemName) {
        String resp = get("/api/payroll/monthly-edit-log?monthlyId=" + monthlyIdOf(e)
                + "&itemId=" + itemId(itemName));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.rows", List.class);
    }

    /** 单行读面 (三合计 + 状态) */
    private Map<?, ?> monthlyRowOf(long e) {
        String resp = get("/api/payroll/monthly?id=" + monthlyIdOf(e));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.parse(resp).read("$.data.rows", Map.class);
    }

    /** 统计列夹具 (组 + 组内员工 + 每月手填固定项) */
    private record StatFixture(long groupId, long employeeId, long handFillId) {
    }

    /** 统计列夹具组 (模板 = 基本工资 + 岗位津贴 + 工龄工资 + 每月手填固定项 + 统计列, 源同前; 工龄 2 年 = 100) */
    private StatFixture statFixture(String statName) {
        long handFill = Long.parseLong(dataValue(saveItem(null, "月填固定项" + SEQ.incrementAndGet(), 1, Map.of("fixedValueMode", 2)), "id"));
        long stat = statItem(statName, List.of(baseId, postId, itemId(SENIORITY)));
        long groupId = group(template(List.of(baseId, postId, itemId(SENIORITY), handFill, stat)));
        long e = onboard(uniq(), "统计列员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, e);
        return new StatFixture(groupId, e, handFill);
    }

    private Map<?, ?> detailColumn(long e, String itemName) {
        String resp = get("/api/payroll/monthly?id=" + monthlyIdOf(e));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        for (Map<?, ?> col : JsonPath.<List<Map<?, ?>>>read(resp, "$.data.rows.columns")) {
            if (itemName.equals(col.get("itemName"))) {
                return col;
            }
        }
        return Map.of();
    }

    @Test
    @DisplayName("手改源值 → 统计列联动 (V268): 贴片链路 (改工龄工资) 统计列即时跟; 重算链路 (改固定值回待计算) 重算后覆盖; 统计列点改值拒 SAL-1045")
    void statColumnFollowsSourceEdits() {
        String stat = "补贴合计" + SEQ.incrementAndGet();
        StatFixture f = statFixture(stat);
        long e = f.employeeId();
        assertThat(code(generateAndCalculate(f.groupId()))).as("生成成功 (源全在模板)").isEqualTo("OK");
        assertThat(columnsOf(e).get(stat)).as("8000 + 1000 + 工龄 100").isEqualByComparingTo("9100");
        BigDecimal netBefore = netOf(e);

        // 贴片链路 (refreshDerivedAfterPatch): 工龄工资 100 → 150, 统计列即时重算
        assertThat(code(patchSeniority(e, "150"))).isEqualTo("OK");
        assertThat(columnsOf(e).get(stat)).as("贴片后统计列即时跟").isEqualByComparingTo("9150");
        assertThat(statusOf(e)).as("贴片不回待计算 (派生面即时刷新)").isEqualTo(2);
        assertThat(basisOf(e, stat)).contains(SENIORITY).contains("150.00");
        assertThat(netOf(e)).as("统计列四布尔恒 false, 不进实发 (只 +50 不是 +100, 防双重计入)")
                .isEqualByComparingTo(netBefore.add(new BigDecimal("50")));

        // 重算链路 (recalcRow): 每月手填固定值列直改回待计算 (不即时刷新), 重算后统计列覆盖
        String edited = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(f.handFillId()), "amount", "9000"));
        assertThat(code(edited)).as(edited).isEqualTo("OK");
        assertThat(statusOf(e)).as("固定值直改回待计算, 统计列等重算").isEqualTo(1);
        assertThat(columnsOf(e).get(stat)).as("待计算期不刷派生面").isEqualByComparingTo("9150");
        assertThat(code(post("/api/payroll/monthly/calculate", period(f.groupId())))).isEqualTo("OK");
        assertThat(columnsOf(e).get(stat)).as("重算冲销工龄贴片: 8000 + 1000 + 工龄 100 (月填列不在统计源)").isEqualByComparingTo("9100");

        // 统计列 stage 2 只读: 月表点改值拒 SAL-1045
        String readonly = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(itemId(stat)), "amount", "1"));
        assertThat(code(readonly)).as(readonly).isEqualTo("SAL-1045");
    }

    @Test
    @DisplayName("引擎列覆盖贴片: 改工龄工资 → 生效值=贴片值+原计算值留档, 状态不回待计算, 三合计即时刷新")
    void patchEngineColumnOverridesValue() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        BigDecimal before = columnsOf(e).get(SENIORITY);
        BigDecimal netBefore = netOf(e);
        BigDecimal patchAmount = new BigDecimal("88.88");

        String resp = patchSeniority(e, "88.88");
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(e).get(SENIORITY)).isEqualByComparingTo(patchAmount);
        assertThat(statusOf(e)).as("贴片覆盖不回待计算 (回 1 会被确认闸拦)").isEqualTo(2);
        Map<?, ?> col = detailColumn(e, SENIORITY);
        assertThat(col.get("overridden")).isEqualTo(true);
        assertThat(new BigDecimal(String.valueOf(col.get("origAmount")))).isEqualByComparingTo(before);
        assertThat(netOf(e)).as("贴片写后实发即时重算 (工龄为应发且参与实发)")
                .isEqualByComparingTo(netBefore.add(patchAmount.subtract(before)));
        // opLog detail 升级「旧值→新值」
        String opDetail = jdbc.queryForObject(
                "select detail from hros_sal_op_log where module = 5 and action = 10 "
                        + "order by id desc limit 1", String.class);
        assertThat(opDetail).contains(SENIORITY).contains("→").contains("88.88");
    }

    @Test
    @DisplayName("恢复原值: revert → 回计算值清贴片位, 三合计还原, 留痕 revert·手动恢复; 无贴片可恢复拒 SAL-1121")
    void revertRestoresComputedValue() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        BigDecimal before = columnsOf(e).get(SENIORITY);
        BigDecimal netBefore = netOf(e);
        assertThat(code(patchSeniority(e, "88.88"))).isEqualTo("OK");

        String resp = revert(e, SENIORITY);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(e).get(SENIORITY)).isEqualByComparingTo(before);
        Map<?, ?> col = detailColumn(e, SENIORITY);
        assertThat(col.get("overridden")).isEqualTo(false);
        assertThat(col.get("origAmount")).isNull();
        assertThat(netOf(e)).isEqualByComparingTo(netBefore);
        List<Map<String, Object>> logs = editLogs(e, SENIORITY);
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0).get("source")).isEqualTo(3);
        assertThat(String.valueOf(logs.get(0).get("reason"))).contains("恢复");
        assertThat(logs.get(1).get("source")).isEqualTo(2);

        String again = revert(e, SENIORITY);
        assertThat(code(again)).as(again).isEqualTo("SAL-1121");
    }

    @Test
    @DisplayName("重算冲销贴片: 贴片不参与重算输入 —— calculate 冲销贴片回计算值并留痕 (原因=重算冲销)")
    void recalcRevertsPatch() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        BigDecimal engineValue = columnsOf(e).get(SENIORITY);
        assertThat(code(patchSeniority(e, "88.88"))).isEqualTo("OK");

        assertThat(code(post("/api/payroll/monthly/calculate", period(v7GroupId)))).isEqualTo("OK");
        assertThat(columnsOf(e).get(SENIORITY)).as("重算 = 冲销贴片 → 新计算值").isEqualByComparingTo(engineValue);
        assertThat(detailColumn(e, SENIORITY).get("overridden")).isEqualTo(false);
        List<Map<String, Object>> logs = editLogs(e, SENIORITY);
        assertThat(logs.get(0).get("source")).isEqualTo(3);
        assertThat(String.valueOf(logs.get(0).get("reason"))).contains("重算");
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("oldAmount")))).isEqualByComparingTo("88.88");
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("newAmount")))).isEqualByComparingTo(engineValue);
    }

    @Test
    @DisplayName("固定值分类分流 (D11/D32): 基准值格改值拒 SAL-1124; 每月手填格照旧持久值直改回待计算, 留痕 direct")
    void fixedColumnEditFollowsMode() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        assertThat(code(post("/api/payroll/monthly/edit-value", Map.of("monthlyId",
                String.valueOf(monthlyIdOf(e)), "itemId", String.valueOf(baseId), "amount", "9000"))))
                .as("基本工资 V281 归基准值, 月度单禁改").isEqualTo("SAL-1124");
        assertThat(statusOf(e)).isEqualTo(2);
        String name = "月填基本项" + SEQ.incrementAndGet();
        long handFill = Long.parseLong(dataValue(saveItem(null, name, 1, Map.of("fixedValueMode", 2)), "id"));
        long groupId = group(template(List.of(handFill)));
        long other = onboard(uniq(), "月填固定员" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, other);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        BigDecimal before = columnsOf(other).getOrDefault(name, BigDecimal.ZERO);
        String resp = post("/api/payroll/monthly/edit-value", Map.of("monthlyId",
                String.valueOf(monthlyIdOf(other)), "itemId", String.valueOf(handFill), "amount", "900"));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(other).get(name)).isEqualByComparingTo("900");
        assertThat(statusOf(other)).as("直改回待计算 dirty (既有)").isEqualTo(1);
        assertThat(detailColumn(other, name).get("overridden")).isEqualTo(false);
        List<Map<String, Object>> logs = editLogs(other, name);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("source")).isEqualTo(1);
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("oldAmount")))).isEqualByComparingTo(before);
    }

    @Test
    @DisplayName("锁定月全锁: 贴片写与恢复一律 SAL-1043 (既有闸不动)")
    void lockedMonthRejectsPatchAndRevert() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        assertThat(code(post("/api/payroll/monthly/confirm", period(v7GroupId)))).isEqualTo("OK");
        assertThat(code(patchSeniority(e, "88.88"))).isEqualTo("SAL-1043");
        assertThat(code(revert(e, SENIORITY))).isEqualTo("SAL-1043");
    }

    @Test
    @DisplayName("个税列可手填 (1b 刀: 财务申报后填税额; 值落 tax_amount 并扣减实发, 不改应发)")
    void taxColumnManualEntry() {
        long taxItem = itemId("个人所得税");
        long taxGroup = group(template(List.of(baseId, fullId, itemId(SENIORITY), taxItem)));
        long e = onboard(uniq(), "个税组员" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(taxGroup, e);
        assertThat(code(generateAndCalculate(taxGroup))).isEqualTo("OK");
        Map<?, ?> before = monthlyRowOf(e);
        BigDecimal grossBefore = new BigDecimal(String.valueOf(before.get("grossAmount")));
        BigDecimal netBefore = new BigDecimal(String.valueOf(before.get("netAmount")));
        assertThat(new BigDecimal(String.valueOf(before.get("taxAmount")))).isEqualByComparingTo("0");
        String resp = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(taxItem), "amount", "123.45"));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        Map<?, ?> after = monthlyRowOf(e);
        assertThat(new BigDecimal(String.valueOf(after.get("taxAmount")))).isEqualByComparingTo("123.45");
        // 税列手填: 应发不变 (不进应发聚合), 实发按 include_net 扣减
        assertThat(new BigDecimal(String.valueOf(after.get("grossAmount")))).isEqualByComparingTo(grossBefore);
        assertThat(new BigDecimal(String.valueOf(after.get("netAmount"))))
                .isEqualByComparingTo(netBefore.subtract(new BigDecimal("123.45")));
    }

    @Test
    @DisplayName("整表网格读面: 组×期全量行带列值快照, 贴片格带 overridden/origAmount; 列含全部模板项目")
    void gridReadExposesPatches() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        BigDecimal engineValue = columnsOf(e).get(SENIORITY);
        assertThat(code(patchSeniority(e, "88.88"))).isEqualTo("OK");
        List<Map<String, Object>> rows = gridRows(v7GroupId);
        assertThat(rows).isNotEmpty();
        Map<String, Object> row = rows.stream()
                .filter(r -> String.valueOf(r.get("employeeId")).equals(String.valueOf(e)))
                .findFirst().orElseThrow();
        assertThat(row.get("employeeName")).isEqualTo(nameOf(e));
        assertThat(new BigDecimal(String.valueOf(row.get("netAmount"))))
                .isEqualByComparingTo(netOf(e));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cols = (List<Map<String, Object>>) row.get("columns");
        assertThat(cols).extracting(c -> c.get("itemName")).contains(SENIORITY, "基本工资");
        Map<String, Object> sen = cols.stream()
                .filter(c -> SENIORITY.equals(c.get("itemName"))).findFirst().orElseThrow();
        assertThat(sen.get("overridden")).isEqualTo(true);
        assertThat(new BigDecimal(String.valueOf(sen.get("origAmount"))))
                .isEqualByComparingTo(engineValue);
    }

    @Test
    @DisplayName("留痕读面: 单×列最新在前, 三来源词面与操作人快照齐")
    void editLogReadLatestFirst() {
        long e = member(2024, 1, 5);
        seed(e, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        assertThat(code(patchSeniority(e, "88.88"))).isEqualTo("OK");
        assertThat(code(patchSeniority(e, "66.66"))).isEqualTo("OK");
        List<Map<String, Object>> logs = editLogs(e, SENIORITY);
        assertThat(logs).hasSize(2);
        assertThat(new BigDecimal(String.valueOf(logs.get(0).get("newAmount")))).isEqualByComparingTo("66.66");
        assertThat(new BigDecimal(String.valueOf(logs.get(1).get("newAmount")))).isEqualByComparingTo("88.88");
        assertThat(String.valueOf(logs.get(0).get("sourceText"))).contains("覆盖");
        assertThat(String.valueOf(logs.get(0).get("operatorName"))).isNotBlank();
        assertThat(String.valueOf(logs.get(0).get("time"))).isNotBlank();
    }
}

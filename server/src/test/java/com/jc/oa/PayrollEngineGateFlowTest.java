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
 * 薪酬项目组件化刀的闸与写侧端到端 (2026-11-09; 夹具口径见 PayrollEngineTestSupport):
 * V292 整组封账刀: 未封账计算拒 SAL-1133 且不产单 (逐人落档闸 SAL-1113 退役) / 纯固定值组封账后照算 /
 * 类型 7 撤手填 = 覆盖贴片 / 项目计算类型与配置写侧规则 (SAL-1114~1118)。
 */
class PayrollEngineGateFlowTest extends PayrollEngineTestSupport {

    @Test
    @DisplayName("考勤封账闸 (SAL-1133): 未封账整批拒且不产单, 点名考勤组/年月; 封账后能算")
    void attendanceSealGateBlocksWholeBatch() {
        long ok = member(2024, 1, 5);
        seed(ok, 21, 0, 0, "0", "0", 0);
        long draft = member(2024, 1, 5);
        seed(draft, 21, 0, 0, "0", "0", 0);
        long sealed = member(2024, 1, 5);
        seed(sealed, 21, 0, 0, "0", "0", 0);
        member(2024, 1, 5);
        String groupName = jdbc.queryForObject("select name from hros_att_group where id = ?",
                String.class, attGroupId);
        String resp = post("/api/payroll/monthly/calculate", period(v7GroupId));
        assertThat(code(resp)).as(resp).isEqualTo("SAL-1133");
        assertThat(JsonPath.<String>read(resp, "$.message")).contains(groupName).contains("2026年10月");
        assertThat(jdbc.queryForObject("select count(*) from hros_sal_monthly where group_id = ? "
                + "and deleted = false", Integer.class, v7GroupId)).as("未封账不产生任何单").isZero();

        seedSealedMonth(v7GroupId);
        assertThat(code(post("/api/payroll/monthly/calculate", period(v7GroupId)))).isEqualTo("OK");
        assertThat(statusOf(ok)).as("封账后全员已计算").isEqualTo(2);
        assertThat(statusOf(draft)).isEqualTo(2);
    }

    @Test
    @DisplayName("纯固定值组封账后照算 (逐人落档闸 SAL-1113 退役, 无月报也不拦)")
    void fixedOnlyGroupCalculatesAfterSeal() {
        long fixedGroup = group(template(List.of(baseId, fullId)));
        long plain = onboard(uniq(), "固定值员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(fixedGroup, plain);
        assertThat(code(generateAndCalculate(fixedGroup))).as("封账后没月报也能算").isEqualTo("OK");
    }

    @Test
    @DisplayName("V271 守恒: 企业设置表不存在时 kind12 月计薪工时 = 组自定义天数 × 8")
    void settingsRetirementConservation() {
        assertThat(jdbc.queryForObject("select to_regclass('hros_sal_company_settings')", String.class))
                .as("企业设置表随 V271 退役").isNull();
        // kind12 月计薪工时回落: 组自定义 20 天 × 8 = 160 小时, 时薪 45.5 → 7280.00
        long hourlyId = Long.parseLong(dataValue(saveItem(null, "时薪" + SEQ.incrementAndGet(), 1,
                Map.of("defaultAmount", "45.5")), "id"));
        String timedName = "计时工资" + SEQ.incrementAndGet();
        long timedId = Long.parseLong(dataValue(saveItem(null, timedName, 1, Map.of(
                "valueKind", 12, "hourWageBaseItemId", String.valueOf(hourlyId))), "id"));
        long timedTemplate = template(List.of(hourlyId, timedId));
        long timedGroup = group(timedTemplate, Map.of("customDays", "20"));
        long timedEmp = onboard(uniq(), "守恒计时员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(timedGroup, timedEmp);
        assertThat(code(generateAndCalculate(timedGroup))).isEqualTo("OK");
        assertThat(columnsOf(timedEmp).get(timedName)).isEqualByComparingTo("7280.00");
        assertThat(basisOf(timedEmp, timedName)).contains("160.00");
    }

    @Test
    @DisplayName("类型 7 撤手填 (V287): 改值 = 覆盖贴片, 状态不动; 重算冲销回引擎计算值且旧手填不再保留")
    void lateEarlyOverridePatch() {
        long e = member(2024, 1, 5);
        seed(e, 21, 1, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        assertThat(columnsOf(e).get(LATE)).as("迟到 1 次 = 全勤扣除 30, 无手填").isEqualByComparingTo("30");
        String patched = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)), "itemId", String.valueOf(itemId(LATE)),
                "amount", "50"));
        assertThat(code(patched)).as(patched).isEqualTo("OK");
        assertThat(statusOf(e)).as("引擎列改值 = 覆盖贴片, 状态不回待计算").isEqualTo(2);
        assertThat(columnsOf(e).get(LATE)).isEqualByComparingTo("50");
        assertThat(basisOf(e, LATE)).doesNotContain("手填");
        assertThat(code(post("/api/payroll/monthly/calculate", period(v7GroupId)))).isEqualTo("OK");
        assertThat(columnsOf(e).get(LATE)).as("重算 = 冲销贴片回计算值, 手填位已退役不保留")
                .isEqualByComparingTo("30");

        // 纯引擎列 (kind 8) 同语义: 覆盖贴片 → 重算冲销回计算值
        BigDecimal otEngine = columnsOf(e).get(OT);
        String otPatched = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)), "itemId", String.valueOf(itemId(OT)),
                "amount", "10"));
        assertThat(code(otPatched)).as(otPatched).isEqualTo("OK");
        assertThat(statusOf(e)).isEqualTo(2);
        assertThat(code(post("/api/payroll/monthly/calculate", period(v7GroupId)))).isEqualTo("OK");
        assertThat(columnsOf(e).get(OT)).as("重算 = 冲销贴片回计算值").isEqualByComparingTo(otEngine);
    }

    @Test
    @DisplayName("统计列写侧 (V268): 源为空 / 选自己 / 选另一个统计项 / 选已停用项 → SAL-1117 指名; 四布尔传 true 落库回显仍 false")
    void statItemWriteRules() {
        String statName = "补贴合计" + SEQ.incrementAndGet();
        String empty = saveItem(null, statName, 1, Map.of("valueKind", 13));
        assertThat(code(empty)).as("源为空").isEqualTo("SAL-1117");
        assertThat(JsonPath.<String>read(empty, "$.message")).contains("至少选一个源项目");

        long first = statItem(statName, List.of(baseId));
        String self = saveItem(String.valueOf(first), statName, 1, Map.of("valueKind", 13,
                "statSourceItemIds", List.of(String.valueOf(first))));
        assertThat(code(self)).as("源选自己").isEqualTo("SAL-1117");
        assertThat(JsonPath.<String>read(self, "$.message")).contains(statName);

        String nested = saveItem(null, "扣款合计" + SEQ.incrementAndGet(), 2, Map.of("valueKind", 13,
                "statSourceItemIds", List.of(String.valueOf(first))));
        assertThat(code(nested)).as("源选另一个统计项").isEqualTo("SAL-1117");
        assertThat(JsonPath.<String>read(nested, "$.message")).contains(statName);

        String truthy = saveItem(null, "布尔合计" + SEQ.incrementAndGet(), 1, Map.of("valueKind", 13,
                "statSourceItemIds", List.of(String.valueOf(baseId)),
                "includeGross", true, "taxable", true, "includeNet", true, "includeCost", true));
        assertThat(code(truthy)).as(truthy).isEqualTo("OK");
        assertThat(dataValue(truthy, "includeGross")).as("统计列纯展示, 四布尔写侧强制 false").isEqualTo("false");
        assertThat(dataValue(truthy, "taxable")).isEqualTo("false");
        assertThat(dataValue(truthy, "includeNet")).isEqualTo("false");
        assertThat(dataValue(truthy, "includeCost")).isEqualTo("false");

        // 已停用源: 造临时项目 → 停用 → 选它作源拒 SAL-1117 指名 (不动系统项目, 免污染后续用例)
        long off = Long.parseLong(dataValue(saveItem(null, "停用源项目" + SEQ.incrementAndGet(), 1,
                Map.of("defaultAmount", "100")), "id"));
        assertThat(code(post("/api/payroll/item/toggle", Map.of("id", String.valueOf(off)))))
                .isEqualTo("OK");
        String disabled = saveItem(null, "停用源合计" + SEQ.incrementAndGet(), 1, Map.of("valueKind", 13,
                "statSourceItemIds", List.of(String.valueOf(off))));
        assertThat(code(disabled)).as("源选已停用项").isEqualTo("SAL-1117");
        assertThat(JsonPath.<String>read(disabled, "$.message")).contains("停用源项目");
    }

    @Test
    @DisplayName("计算模板闸 (V268 SAL-1122): 统计项源全在当月模板列 + 同模板两列统计 → 计算成功; 源不在模板 → 计算拒并指名统计项与缺失源")
    void statSourceMustBeInTemplate() {
        String nameA = "统计源A" + SEQ.incrementAndGet();
        String nameB = "统计源B" + SEQ.incrementAndGet();
        long a = Long.parseLong(dataValue(saveItem(null, nameA, 1, Map.of("defaultAmount", "3000")), "id"));
        long b = Long.parseLong(dataValue(saveItem(null, nameB, 1, Map.of("defaultAmount", "500")), "id"));
        String statName = "补贴合计" + SEQ.incrementAndGet();
        long stat = statItem(statName, List.of(a, b));
        // 同模板两列统计 (补贴合计 + 扣款合计) 保存/计算均放行 (SAL-1118 例外)
        long stat2 = statItem("扣款合计" + SEQ.incrementAndGet(), List.of(b));

        long full = group(template(List.of(a, b, stat, stat2)));
        bind(full, onboard(uniq(), "统计闸员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5)));
        assertThat(code(generateAndCalculate(full))).as("源全在模板 → 放行")
                .isEqualTo("OK");

        long missing = group(template(List.of(a, stat)));
        bind(missing, onboard(uniq(), "统计闸员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5)));
        seedSealedMonth(missing);
        String resp = post("/api/payroll/monthly/calculate", period(missing));
        assertThat(code(resp)).as(resp).isEqualTo("SAL-1122");
        assertThat(JsonPath.<String>read(resp, "$.message")).contains(statName).contains(nameB);
    }

    @Test
    @DisplayName("写侧: 系统项目改类型拒 1115 / 方向不符拒 1116 / 缺配置或绑错拒 1117 / 模板同类型两列拒 1118")
    void itemWriteRules() {
        assertThat(code(saveItem(String.valueOf(itemId(SENIORITY)), SENIORITY, 1, Map.of("valueKind", 1))))
                .isEqualTo("SAL-1115");
        assertThat(code(saveItem(null, uniq(), 1, Map.of("valueKind", 5)))).isEqualTo("SAL-1116");
        assertThat(code(saveItem(null, uniq(), 2, Map.of("valueKind", 5)))).isEqualTo("SAL-1117");
        String bad = saveItem(null, uniq(), 2, Map.of("valueKind", 5,
                "dayWageBaseItemIds", List.of(String.valueOf(itemId(OT)))));
        assertThat(code(bad)).as("基数项只能绑固定值应发").isEqualTo("SAL-1117");
        String ok = saveItem(null, uniq(), 2, Map.of("valueKind", 5,
                "dayWageBaseItemIds", List.of(String.valueOf(baseId))));
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        long second = Long.parseLong(dataValue(ok, "id"));
        String dup = post("/api/payroll/template/save", Map.of("name", "T-" + uniq(),
                "itemIds", List.of(String.valueOf(itemId(PERSONAL)), String.valueOf(second))));
        assertThat(code(dup)).isEqualTo("SAL-1118");
    }
}

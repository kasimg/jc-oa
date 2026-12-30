package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 切片 3 端到端 (计划 §3.1 #8-17; 方案 D27-D33/D37-D39/D42): 生成=计算 (事实闸未齐折「待计算」+
 * warnings, 单据与社保台账照落) / 重算按档案现值重取基准值列 (个税手填、每月手填列不动) /
 * 模板增删列 / 新挂组员补建且换组人跳过 / 锁定批整批拒且不补建 / 社保台账先清系统行再写。
 * 夹具口径见 {@link PayrollEngineTestSupport} (YEAR/MONTH 固定 2026-10)。
 */
class PayrollMonthlyRecalcFlowTest extends PayrollEngineTestSupport {

    private static final int SOURCE_SYSTEM = 2;
    private static final int SOURCE_MANUAL = 1;
    private static final String ENABLE_DATE = "2026-10-01";

    @AfterEach
    void cleanupArchives() {
        jdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like 'V7-%')");
    }

    @Test
    @DisplayName("3.1 #9: 封账后计算 → 已计算 (status=2), 基准值列取档案现值")
    void generateCalculatesWhenFactsReady() {
        long g = group(template(List.of(baseId)));
        long e = employeeOn(g, "生成即算员工");
        saveArchive(e, Map.of(baseId, "8800"));

        String resp = generateAndCalculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(number(resp, "status")).as("封账后计算: 直接已计算").isEqualTo(2);
        assertThat(statusOf(e)).isEqualTo(2);
        assertThat(columnsOf(e).get("基本工资")).isEqualByComparingTo("8800");
    }

    @Test
    @DisplayName("3.1 #8/#13: 逐人落档闸退役 → 无考勤月报也照算 (全零/缺数据只出警告), 单据与社保系统行已落")
    void missingAttendanceRowNoLongerBlocks() {
        long socialBase = itemId("社保基数");
        long g = group(template(List.of(baseId, itemId(PERSONAL), socialBase, itemId("养老"))));
        long e = employeeOn(g, "无月报员工");
        saveArchive(e, Map.of(baseId, "8000", socialBase, "5000"));

        String resp = generateAndCalculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(number(resp, "status")).as("不再折待计算").isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(resp, "$.data.warnings")).isNotEmpty()
                .anyMatch(w -> w.contains(nameOf(e)));
        assertThat(monthlyRows(g, e)).as("单据照建").isEqualTo(1);
        assertThat(statusOf(e)).isEqualTo(2);
        assertThat(socialRows(e, SOURCE_SYSTEM)).as("台账照落").isEqualTo(1);
    }

    @Test
    @DisplayName("3.1 #10/#11: 档案基准值改 9000 后计算 → 工资列取新值; 个税手填 120 不动")
    void recalcRereadsArchiveAndKeepsManualTax() {
        long tax = itemId("个人所得税");
        long g = group(template(List.of(baseId, tax)));
        long e = employeeOn(g, "档案改值员工");
        long version = saveArchive(e, Map.of(baseId, "8000"));
        assertThat(code(generateAndCalculate(g))).isEqualTo("OK");
        assertThat(columnsOf(e).get("基本工资")).isEqualByComparingTo("8000");
        String edited = post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(e)),
                "itemId", String.valueOf(tax), "amount", "120"));
        assertThat(code(edited)).as(edited).isEqualTo("OK");

        rewriteArchive(e, version, Map.of(baseId, "9000"));
        String resp = calculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(e).get("基本工资")).as("重算按档案现值重取").isEqualByComparingTo("9000");
        assertThat(columnsOf(e).get("个人所得税")).as("个税手填不重取").isEqualByComparingTo("120");
        assertThat(statusOf(e)).isEqualTo(2);
    }

    @Test
    @DisplayName("3.1 #8/#15: 模板新增每月手填列 → 重算初值 = 统一金额, 档案有旧值也不取")
    void monthlyFixedNewColumnUsesUnifiedAmount() {
        FixedItem handFill = newFixedItem("月填补贴" + SEQ.incrementAndGet(),
                Map.of("defaultAmount", "3000", "fixedValueMode", 2));
        long t = template(List.of(baseId));
        long g = group(t);
        long e = employeeOn(g, "月填新列员工");
        saveArchive(e, Map.of(baseId, "8000", handFill.id(), "8800"));
        assertThat(code(generateAndCalculate(g))).isEqualTo("OK");

        updateTemplate(t, List.of(baseId, handFill.id()));
        String resp = calculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(e).getOrDefault(handFill.name(), BigDecimal.ZERO))
                .as("每月手填: 统一金额优先, 不取档案旧值").isEqualByComparingTo("3000");
        assertThat(columnsOf(e).get("基本工资")).isEqualByComparingTo("8000");
    }

    @Test
    @DisplayName("3.1 #16: 模板移除一列 → 重算后该列消失, 其余列不变")
    void removedTemplateColumnDisappears() {
        long t = template(List.of(baseId, postId));
        long g = group(t);
        long e = employeeOn(g, "模板删列员工");
        saveArchive(e, Map.of(baseId, "8000"));
        assertThat(code(generateAndCalculate(g))).isEqualTo("OK");
        assertThat(columnsOf(e)).containsKey("岗位津贴");

        updateTemplate(t, List.of(baseId));
        assertThat(code(calculate(g))).isEqualTo("OK");
        assertThat(columnsOf(e)).doesNotContainKey("岗位津贴").containsKey("基本工资");
        assertThat(columnsOf(e).get("基本工资")).isEqualByComparingTo("8000");
    }

    @Test
    @DisplayName("3.1 #14/D37/D29: 快照内缺单重算补建; 已在别组出单的人跳过, 当月留在出单组")
    void backfillAddsSnapshotMemberAndSkipsSwitchedMember() {
        long t = template(List.of(baseId));
        long g = group(t);
        long a = employeeOn(g, "补建组员A");
        saveArchive(a, Map.of(baseId, "8000"));
        long b = employee("补建组员B");
        bind(g, b);
        saveArchive(b, Map.of(baseId, "8100"));
        seedSealedMonth(g);
        assertThat(monthlyRows(g, a)).isEqualTo(1);
        assertThat(monthlyRows(g, b)).isEqualTo(1);
        jdbc.update("delete from hros_sal_monthly where employee_id = ? and stat_year = ? and stat_month = ?",
                b, YEAR, MONTH);

        String resp = calculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(monthlyRows(g, b)).as("快照成员缺单补建").isEqualTo(1);
        assertThat(number(resp, "affectedCount")).as("补建人数计入重做行数").isEqualTo(2);
        assertThat(statusOf(b)).isEqualTo(2);
        assertThat(columnsOf(b).get("基本工资")).isEqualByComparingTo("8100");

        long other = group(template(List.of(baseId)));
        long c = employeeOn(other, "换组组员C");
        saveArchive(c, Map.of(baseId, "7000"));
        assertThat(code(generateAndCalculate(other))).isEqualTo("OK");
        assertThat(monthlyRows(other, c)).isEqualTo(1);
        String unbound = post("/api/attendance/member/unbind", Map.of(
                "groupId", String.valueOf(attGroupOf(other)),
                "employeeIds", List.of(String.valueOf(c)), "confirmUnsettled", true));
        assertThat(code(unbound)).as(unbound).isEqualTo("OK");
        bind(g, c);
        refreshSnapshot(g);

        String skipped = calculate(g);
        assertThat(code(skipped)).as("别组已有单 → 跳过不报错").isEqualTo("OK");
        assertThat(number(skipped, "affectedCount")).isEqualTo(2);
        assertThat(monthlyRows(g, c)).as("不重复出单").isEqualTo(0);
        assertThat(groupOfMonthly(c)).as("当月留在出单组").isEqualTo(other);
    }

    @Test
    @DisplayName("3.1 #12/D19: 快照补建先于批态闸 → 含锁定单整批拒 SAL-1043, 新单留待计算")
    void lockedBatchRejectsAfterBackfill() {
        long g = group(template(List.of(baseId)));
        long a = employeeOn(g, "锁定组员A");
        saveArchive(a, Map.of(baseId, "8000"));
        assertThat(code(generateAndCalculate(g))).isEqualTo("OK");
        assertThat(code(post("/api/payroll/monthly/confirm", period(g)))).isEqualTo("OK");

        long b = employee("锁定新组员B");
        bind(g, b);
        saveArchive(b, Map.of(baseId, "8100"));
        refreshSnapshot(g);
        String resp = calculate(g);
        assertThat(code(resp)).as("锁定整批拒").isEqualTo("SAL-1043");
        assertThat(monthlyRows(g, b)).as("补建先于批态闸 (D19 顺序)").isEqualTo(1);
        assertThat(statusOf(b)).isEqualTo(1);
        assertThat(statusOf(a)).isEqualTo(3);
    }

    @Test
    @DisplayName("3.1 #17/D42: 社保基数改 0 → 系统台账行消失, 人事手录行保留")
    void recalcClearsSystemSocialRowsOnly() {
        long socialBase = itemId("社保基数");
        long g = group(template(List.of(socialBase, itemId("养老"))));
        long e = employeeOn(g, "台账清理员工");
        long version = saveArchive(e, Map.of(socialBase, "5000"));
        assertThat(code(generateAndCalculate(g))).isEqualTo("OK");
        assertThat(socialRows(e, SOURCE_SYSTEM)).isEqualTo(1);

        String manual = post("/api/social/record/save", Map.of(
                "employeeId", String.valueOf(e), "statYear", YEAR, "statMonth", MONTH,
                "fundKind", 2, "baseAmount", "1000", "companyAmount", "100",
                "personalAmount", "100", "status", 1));
        assertThat(code(manual)).as(manual).isEqualTo("OK");
        assertThat(socialRows(e, SOURCE_MANUAL)).isEqualTo(1);

        rewriteArchive(e, version, Map.of(socialBase, "0"));
        String resp = calculate(g);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(socialRows(e, SOURCE_SYSTEM)).as("基数 0 = 系统行清掉不重写").isEqualTo(0);
        assertThat(socialRows(e, SOURCE_MANUAL)).as("手录行不动").isEqualTo(1);
    }

    // ==== 夹具件 ====

    /** 建员工并挂组 (固定 2024-01-05 入职), 返回 id */
    private long employee(String name) {
        return onboard(uniq(), name + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
    }

    private long employeeOn(long groupId, String name) {
        long id = employee(name);
        bind(groupId, id);
        return id;
    }

    private record FixedItem(long id, String name) {
    }

    private FixedItem newFixedItem(String name, Map<String, Object> extra) {
        String resp = saveItem(null, name, 1, extra);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return new FixedItem(Long.parseLong(dataValue(resp, "id")), name);
    }

    /** 计算响应 (窗口期由 period 夹具给) */
    private String calculate(long groupId) {
        return post("/api/payroll/monthly/calculate", period(groupId));
    }

    /** 档案落一版 (items = 项目 id → 金额串, 生效日 = 当月 1 号), 返回版本 id */
    private long saveArchive(long employeeId, Map<Long, String> amounts) {
        List<Map<String, Object>> items = new ArrayList<>();
        amounts.forEach((itemId, amount) -> items.add(Map.of(
                "itemId", String.valueOf(itemId), "amount", amount)));
        String resp = post("/api/payroll/archive/save", Map.of(
                "employeeId", String.valueOf(employeeId), "enableDate", ENABLE_DATE,
                "source", 1, "items", items));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(resp).read("$.data", Object.class)));
    }

    /** 档案改值 (表格覆盖语义: 删同月 1 号旧版再落新版) */
    private void rewriteArchive(long employeeId, long oldVersionId, Map<Long, String> amounts) {
        String deleted = post("/api/payroll/archive/delete", Map.of("id", String.valueOf(oldVersionId)));
        assertThat(code(deleted)).as(deleted).isEqualTo("OK");
        saveArchive(employeeId, amounts);
    }

    /** 模板编辑 (同 id 改名外仅换 itemIds; 名字取库内现值) */
    private void updateTemplate(long templateId, List<Long> itemIds) {
        String name = jdbc.queryForObject("select name from hros_sal_template where id = ?",
                String.class, templateId);
        String resp = post("/api/payroll/template/save", Map.of("id", String.valueOf(templateId),
                "name", name, "itemIds", itemIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    /** 组×员工当月单据张数 (跨组避开: 本表口径带 group_id) */
    private int monthlyRows(long groupId, long employeeId) {
        return jdbc.queryForObject("""
                select count(*) from hros_sal_monthly
                where group_id = ? and employee_id = ? and stat_year = ? and stat_month = ? and deleted = false
                """, Integer.class, groupId, employeeId, YEAR, MONTH);
    }

    /** 员工当月社保台账行数 (source 1 手录 / 2 计薪联动) */
    private int socialRows(long employeeId, int source) {
        return jdbc.queryForObject("""
                select count(*) from hros_soc_record
                where employee_id = ? and stat_year = ? and stat_month = ? and source = ? and deleted = false
                """, Integer.class, employeeId, YEAR, MONTH, source);
    }

    private long groupOfMonthly(long employeeId) {
        return jdbc.queryForObject("select group_id from hros_sal_monthly where employee_id = ? "
                + "and stat_year = ? and stat_month = ? and deleted = false",
                Long.class, employeeId, YEAR, MONTH);
    }
}
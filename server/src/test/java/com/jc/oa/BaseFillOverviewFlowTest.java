package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 填报总览 + 月结工作台 server 面 (V238 刀 A-1, 定案 8/9/20): 量变留痕 (值变即落痕不抵消/
 * 自改代改/值不变不落)、填报总览聚合 (填报天数/缺填天数/合计/修改次数/格子锁态/kw 筛)、
 * 点结对账 (保底现算 + 考勤对照)、floor_qty 后设闸 (leader 点闸/超上限/点结后拒)、
 * est_qty 下发 (可空仅参考不参与计算)、点结通知 (重结重发)。
 * 用例期望按「今天 = 本月 6 号」写成 (OaTime.pinForTest, 例后复位, 同 BaseSettleCalcTest)。
 */
class BaseFillOverviewFlowTest extends BaseTestSupport {

    private static final String YM = YearMonth.now().toString();

    @BeforeEach
    void pinTodayToSixth() {
        // 考勤月报为跨用例共享表 (cleanTables 只清 base_*), 逐例清本夹具员工行防串
        jdbc.update("delete from hros_att_monthly where employee_id in (?, ?)",
                memberEmpId, leaderEmpId);
        OaTime.pinForTest(YearMonth.now().atDay(6).atTime(10, 0));
    }

    @AfterEach
    void releaseClock() {
        // 月报行例后也清: 当月行残留会污染同 JVM 其它「按整月全量」断言的用例 (2026-12-17 NB04)
        jdbc.update("delete from hros_att_monthly where employee_id in (?, ?)",
                memberEmpId, leaderEmpId);
        OaTime.pinForTest(null);
    }

    /** 任务 (负责人 = leader) + 成员在册 1 号起 + 3/6 号两天日报 (15/25); 回任务 id */
    private long seededTask() {
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注", "leaderEmpId", leaderEmpId));
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
        joinMember(taskId, memberEmpId, monthDay(1));
        daily(taskId, monthDay(3), memberEmpId, 15);
        daily(taskId, monthDay(6), memberEmpId, 25);
        return taskId;
    }

    /** 量变落痕: 首报落 (null→15)、覆盖落 (15→25)、同量重放不落、代改落 (标识+操作人) */
    @Test
    void dailyLog_trailOnValueChange_only() {
        long taskId = seededTask();
        // 造数即两条首报 (3号 null→15 / 6号 null→25); 3 号覆盖 15→25 = 第 3 条
        assertThat(code(daily(taskId, monthDay(3), memberEmpId, 25))).isEqualTo("OK");
        assertThat(trailCount(taskId)).isEqualTo(3);
        // 同量重放 (值不变) 不落痕
        assertThat(code(daily(taskId, monthDay(3), memberEmpId, 25))).isEqualTo("OK");
        assertThat(trailCount(taskId)).isEqualTo(3);
        // 3 号最新行 = 值变落痕 15→25, 自改
        Map<String, Object> overwrite = jdbc.queryForMap(
                "select old_qty, new_qty, self_flag, operator_name from base_task_daily_log "
                        + "where task_id = ? and report_date = ? order by id desc limit 1",
                taskId, YearMonth.now().atDay(3));
        assertThat(num(overwrite.get("old_qty"))).isEqualByComparingTo("15");
        assertThat(num(overwrite.get("new_qty"))).isEqualByComparingTo("25");
        assertThat((Boolean) overwrite.get("self_flag")).isTrue();
        assertThat(String.valueOf(overwrite.get("operator_name"))).isEqualTo(MEMBER_NAME);
        // 首报行 = 从无到有 (old_qty 空)
        Map<String, Object> first = jdbc.queryForMap(
                "select old_qty, self_flag from base_task_daily_log "
                        + "where task_id = ? and report_date = ? order by id limit 1",
                taskId, YearMonth.now().atDay(3));
        assertThat(first.get("old_qty")).isNull();
        assertThat((Boolean) first.get("self_flag")).isTrue();
        // 负责人代改 6 号 → self_flag=false, 操作人 = 负责人姓名快照
        assertThat(code(dailyAs(leaderCookie, taskId, monthDay(6), memberEmpId, 30)))
                .isEqualTo("OK");
        assertThat(trailCount(taskId)).isEqualTo(4);
        Map<String, Object> proxy = jdbc.queryForMap(
                "select old_qty, new_qty, self_flag, operator_name from base_task_daily_log "
                        + "where task_id = ? and report_date = ? order by id desc limit 1",
                taskId, YearMonth.now().atDay(6));
        assertThat(num(proxy.get("old_qty"))).isEqualByComparingTo("25");
        assertThat(num(proxy.get("new_qty"))).isEqualByComparingTo("30");
        assertThat((Boolean) proxy.get("self_flag")).isFalse();
        assertThat(String.valueOf(proxy.get("operator_name"))).isEqualTo(LEADER_NAME);
    }

    /** 填报总览: 组头 (任务+floorQty/estQty+已报合计) + 行 (天数/缺填/合计/修改次数) + 人×日格 */
    @Test
    void overview_groups_rowsCells_kwFilter() {
        long taskId = seededTask();
        assertThat(code(setFloorQty(taskId, 10))).isEqualTo("OK");
        List<Map<String, Object>> groups = rows(fetchAs(OVERVIEW + "?taskId=" + taskId, adminCookie));
        assertThat(groups).hasSize(1);
        Map<String, Object> group = groups.get(0);
        Map<String, Object> task = (Map<String, Object>) group.get("task");
        assertThat(new BigDecimal(String.valueOf(task.get("floorQty")))).isEqualByComparingTo("10");
        assertThat(num(group.get("totalQty"))).isEqualByComparingTo("40");
        List<Map<String, Object>> members = (List<Map<String, Object>>) group.get("members");
        assertThat(members).hasSize(1);
        Map<String, Object> member = members.get(0);
        assertThat(num(member.get("filledDays"))).isEqualByComparingTo("2");
        // 缺填 = 在册 1..今天(6) − 已报 {3,6} = {1,2,4,5}
        assertThat(num(member.get("missingDays"))).isEqualByComparingTo("4");
        // 修改次数 = daily_log 计数 (首报 + 覆盖 = 2; 同量重放不落)
        assertThat(num(member.get("editCount"))).isEqualByComparingTo("2");
        assertThat(num(member.get("totalQty"))).isEqualByComparingTo("40");
        List<Map<String, Object>> cells = (List<Map<String, Object>>) member.get("dailies");
        assertThat(cells).hasSize(2);
        assertThat(String.valueOf(cells.get(0).get("date"))).isEqualTo(monthDay(3));
        assertThat(cells.get(0).get("locked")).isEqualTo(false);
        // 成员关键词筛选: 命中一人 / 落空组仍在行空
        String kw = URLEncoder.encode(MEMBER_NAME, StandardCharsets.UTF_8);
        assertThat(rows(fetchAs(OVERVIEW + "?taskId=" + taskId + "&kw=" + kw, adminCookie)))
                .hasSize(1);
        List<Map<String, Object>> missing = rows(fetchAs(
                OVERVIEW + "?taskId=" + taskId + "&kw=查无此人", adminCookie));
        assertThat(missing).hasSize(1);
        assertThat((List<?>) missing.get(0).get("members")).isEmpty();
        // 点结后历史格锁态翻真 (展开行灰格依据)
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        List<Map<String, Object>> after = rows(fetchAs(OVERVIEW + "?taskId=" + taskId, adminCookie));
        List<Map<String, Object>> lockedCells =
                (List<Map<String, Object>>) ((List<Map<String, Object>>) after.get(0)
                        .get("members")).get(0).get("dailies");
        assertThat(lockedCells).allSatisfy(c -> assertThat(c.get("locked")).isEqualTo(true));
    }

    /** 点结对账: 保底按当前 floorQty 现算 (点结时刻语义) + 考勤出勤对照 (未落档 = null) */
    @Test
    void recon_recomputesOverQty_attendContrast_settledFlag() {
        long taskId = seededTask();
        assertThat(code(setFloorQty(taskId, 10))).isEqualTo("OK");
        insertMonthly(memberEmpId, 18);
        Map<String, Object> shell = JsonPath.parse(
                fetchAs(RECON + "?taskId=" + taskId + "&ym=" + YM, leaderCookie))
                .read("$.data", Map.class);
        assertThat(shell.get("settled")).isEqualTo(false);
        assertThat(num(shell.get("floorQty"))).isEqualByComparingTo("10");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) shell.get("rows");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        // 超量现算 = (15−10) + (25−10) = 20; 合计 40; 填报天数 2
        assertThat(num(row.get("overQty"))).isEqualByComparingTo("20");
        assertThat(num(row.get("totalQty"))).isEqualByComparingTo("40");
        assertThat(num(row.get("filledDays"))).isEqualByComparingTo("2");
        assertThat(num(row.get("attendDays"))).isEqualByComparingTo("18");
        // 未落档成员形态独立用例钉 (attendDays null), 此处成员已有月报行
        assertThat(rows).hasSize(1);
        // 点结后 settled 翻真, 现算与冻结同口径 (foldRows 同源)
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        Map<String, Object> after = JsonPath.parse(
                fetchAs(RECON + "?taskId=" + taskId + "&ym=" + YM, leaderCookie))
                .read("$.data", Map.class);
        assertThat(after.get("settled")).isEqualTo(true);
        List<Map<String, Object>> afterRows = (List<Map<String, Object>>) after.get("rows");
        assertThat(num(afterRows.get(0).get("overQty"))).isEqualByComparingTo("20");
    }

    /** 对账行 = 当月在册成员: 无月报行的成员 attendDays 显式 null (缺报名单现形) */
    @Test
    void recon_attendMissing_memberWithoutMonthlyRow() {
        long taskId = seededTask();
        Map<String, Object> shell = JsonPath.parse(
                fetchAs(RECON + "?taskId=" + taskId, leaderCookie)).read("$.data", Map.class);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) shell.get("rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("attendDays")).isNull();
        // ym 缺省 = 当月 (壳带出)
        assertThat(shell.get("ym")).isEqualTo(YM);
    }

    /** floor_qty 后设闸: member 无点 403 → leader 后设生效 → 点结当月拒 (BASE-1040) */
    @Test
    void floorQty_gates_leaderOnly_lockedAfterSettle() {
        long taskId = seededTask();
        assertThat(statusOf(memberCookie, FLOOR_QTY, Map.of("taskId", taskId, "floorQty", 10)))
                .isEqualTo(403);
        assertThat(code(setFloorQty(taskId, 10))).isEqualTo("OK");
        Map<String, Object> task = (Map<String, Object>) detailOf(taskId).get("task");
        assertThat(new BigDecimal(String.valueOf(task.get("floorQty")))).isEqualByComparingTo("10");
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        assertThat(code(setFloorQty(taskId, 20))).isEqualTo("BASE-1040");
    }

    /** est_qty 下发: 可空仅参考 —— 随行展示、不设上限、不参与超量计算 (保底 0 = 全量计件) */
    @Test
    void estQty_flowsThrough_neverInCalc() {
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注",
                "estQty", 999, "leaderEmpId", leaderEmpId));
        assertThat(code(ok)).isEqualTo("OK");
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
        joinMember(taskId, memberEmpId, monthDay(1));
        daily(taskId, monthDay(3), memberEmpId, 15);
        Map<String, Object> shell = JsonPath.parse(
                fetchAs(RECON + "?taskId=" + taskId, leaderCookie)).read("$.data", Map.class);
        assertThat(num(shell.get("floorQty"))).isEqualByComparingTo("0");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) shell.get("rows");
        // 保底 0 → 超量 = 全量 15 (estQty 999 既不拦也不折)
        assertThat(num(rows.get(0).get("overQty"))).isEqualByComparingTo("15");
    }

    /** 点结通知: 组内成员收站内信 (标题含任务名), 重结 = 重发 (sys_message 跨用例共享, 断相对增量) */
    @Test
    void settleNotifiesMembers_resendOnResettle() {
        long taskId = seededTask();
        long memberUser = jdbc.queryForObject(
                "select id from sys_user where username = ?", Long.class, MEMBER_USER);
        long before = notifyCount(memberUser);
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        assertThat(notifyCount(memberUser)).isEqualTo(before + 1);
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        assertThat(notifyCount(memberUser)).isEqualTo(before + 2);
    }

    // ==== 小件 ====

    private int trailCount(long taskId) {
        return jdbc.queryForObject(
                "select count(*) from base_task_daily_log where task_id = ?", Integer.class, taskId);
    }

    private long notifyCount(long receiverUserId) {
        return jdbc.queryForObject(
                "select count(*) from sys_message where receiver_id = ? and title like ?",
                Long.class, receiverUserId, "任务量已定稿%");
    }

    /** 考勤月报桩 (attend_days 指定; 域内直接造数, monthly 为聚合结果表) */
    private void insertMonthly(long employeeId, int attendDays) {
        jdbc.update("""
                insert into hros_att_monthly (employee_id, stat_year, stat_month, attend_days,
                    created_at, updated_at, deleted)
                values (?, ?, ?, ?, now(), now(), false)
                """, employeeId, YearMonth.now().getYear(), YearMonth.now().getMonthValue(), attendDays);
    }

    /** JSONB/序列化数字 scale 不定 (PG 归一), 统一数值比较 */
    private static BigDecimal num(Object raw) {
        return new BigDecimal(String.valueOf(raw));
    }

    /** 详情壳捷径 (floorQty 行断言用) */
    private Map<String, Object> detailOf(long taskId) {
        String json = fetchAs("/api/base/task-view?id=" + taskId, adminCookie);
        return (Map<String, Object>) rows(json).get(0);
    }

    /** 本月 d 号 (yyyy-MM-dd; 时钟钉 6 号, 1..6 窗口内安全) */
    protected static String monthDay(int day) {
        return YearMonth.now().atDay(day).toString();
    }
}

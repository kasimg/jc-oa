package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地域量结链 (V233 去金额化): 点结 = 当月量定稿 (各人超量值 = Σ max(0, 当日量 − 保底量)
 * 落表冻结, 薪酬闸依据)、已结月日报禁改、重结覆盖、跨月锁、量结留痕快照 (重结不覆盖)。
 * 用例期望按「今天 = 本月 6 号」写成 (在册 1..今天、6 号日报不算未来日), 应用时钟每例钉在本月 6 号
 * (OaTime.pinForTest, 例后复位)。
 */
class BaseSettleCalcTest extends BaseTestSupport {

    private static final String YM = YearMonth.now().toString();

    @BeforeEach
    void pinTodayToSixth() {
        OaTime.pinForTest(YearMonth.now().atDay(6).atTime(10, 0));
    }

    @AfterEach
    void releaseClock() {
        OaTime.pinForTest(null);
    }

    /** 成员 + 两天日报 (3 号量 15, 6 号量 25) */
    /** 成员 + 两天日报 (3 号量 15, 6 号量 25); 保底经 floor-qty 端点后设 (V238 定案 20②) */
    private long seededTask(int floorQty) {
        long taskId = createTask();
        if (floorQty != 0) {
            assertThat(code(setFloorQty(taskId, floorQty))).isEqualTo("OK");
        }
        joinMember(taskId, memberEmpId, monthDay(1));
        daily(taskId, monthDay(3), memberEmpId, 15);
        daily(taskId, monthDay(6), memberEmpId, 25);
        return taskId;
    }

    private long createTask() {
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注",
                "leaderEmpId", leaderEmpId));
        return Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
    }

    @Test
    void settleCalculation_overQtyPerMember_thenLocked() {
        long taskId = seededTask(10);
        String json = postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        assertThat(code(json)).isEqualTo("OK");
        List<Map<String, Object>> settles = rows(fetchAs(
                "/api/base/task-settles?taskId=" + taskId, adminCookie));
        assertThat(settles).hasSize(1);
        List<Map<String, Object>> settleRows = (List<Map<String, Object>>) settles.get(0).get("rows");
        assertThat(settleRows).hasSize(1);
        Map<String, Object> row = settleRows.get(0);
        // 超量值 = (15−10) + (25−10) = 20 (逐日 max(0, 量 − 保底) 求和; 日报即量, 无考勤依赖)
        assertThat(num(row.get("overQty"))).isEqualByComparingTo("20");
        assertThat(settles.get(0).get("overTotal")).isNotNull();
        // 点结后该月日报禁改 (BASE-1024; 今天 = 本月 6 号) —— 量已定稿, 薪酬闸依据
        assertThat(code(daily(taskId, monthDay(6), memberEmpId, 5))).isEqualTo("BASE-1024");
    }

    @Test
    void resettleCoversRows_andLogKeepsEverySnapshot() {
        long taskId = seededTask(10);
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        // 非负责人量结: member 无 act:basetask.member 点, 写闸 HTTP 403 (点闸在前)
        assertThat(statusOf(memberCookie, SETTLE, Map.of("taskId", taskId, "ym", YM))).isEqualTo(403);
        // V238 定案 20②: 当月已点结后保底量锁死 (BASE-1040, 与日报同款月锁; 重结按原保底覆盖重算)
        assertThat(code(setFloorQty(taskId, 20))).isEqualTo("BASE-1040");
        postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", YM));
        List<Map<String, Object>> settles = rows(fetchAs(
                "/api/base/task-settles?taskId=" + taskId, adminCookie));
        assertThat(settles).hasSize(1);
        List<Map<String, Object>> settleRows = (List<Map<String, Object>>) settles.get(0).get("rows");
        // 重结 = 覆盖重算, 数据未变则结果同 (保底已锁, 变化面只剩日报 —— 点结后禁改)
        assertThat(num(settleRows.get(0).get("overQty"))).isEqualByComparingTo("20");
        // 跨月锁: 已结本月后, 更早月份拒 (BASE-1029)
        String early = YearMonth.now().minusMonths(1).toString();
        assertThat(code(postAs(leaderCookie, SETTLE, Map.of("taskId", taskId, "ym", early))))
                .isEqualTo("BASE-1029");
        // 量结留痕: 两次点结各一快照, append-only 不覆盖; 快照含人×单位×超量值
        Map<String, Object> view = detailOf(taskId);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) view.get("settleLogs");
        assertThat(logs).hasSize(2);
        List<Map<String, Object>> firstContent = (List<Map<String, Object>>) logs.get(1).get("rows");
        assertThat(num(firstContent.get(0).get("overQty"))).isEqualByComparingTo("20");
        assertThat(String.valueOf(firstContent.get(0).get("empName"))).isEqualTo(MEMBER_NAME);
        List<Map<String, Object>> lastContent = (List<Map<String, Object>>) logs.get(0).get("rows");
        assertThat(num(lastContent.get(0).get("overQty"))).isEqualByComparingTo("20");
        assertThat(String.valueOf(logs.get(0).get("operatorName"))).isEqualTo(LEADER_NAME);
    }

    /** JSONB/序列化数字 scale 不定 (PG 归一), 统一数值比较 */
    private static BigDecimal num(Object raw) {
        return new BigDecimal(String.valueOf(raw));
    }

    /** 详情壳捷径 (量结留痕断言用) */
    private Map<String, Object> detailOf(long taskId) {
        String json = fetchAs("/api/base/task-view?id=" + taskId, adminCookie);
        return (Map<String, Object>) rows(json).get(0);
    }

    /** 本月 d 号 (与 BaseTaskFlowTest 同口径; 独立类不共父夹具) */
    protected static String monthDay(int day) {
        return YearMonth.now().atDay(day).toString();
    }
}

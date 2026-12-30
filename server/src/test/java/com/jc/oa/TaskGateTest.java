package com.jc.oa;

import com.jc.oa.task.dto.TaskCompleteRequest;
import com.jc.oa.task.dto.TaskDispatchRequest;
import com.jc.oa.task.dto.TaskEditRequest;
import com.jc.oa.task.dto.TaskRetractRequest;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务中心值域闸 (TaskFactory 一处单点): 标题/目标人/时间格式/提醒值域/定位参数, 以及 2026-10-31 新增的
 * TASK-1020「没有期望完成时间却给了提醒规则」—— 老口径是静默丢弃, 用户以为提醒已设其实一条不发。
 * 前端表单在结构上发不出这种请求 (没时间加不了规则、清时间清规则), 这条闸兜的是别的调用方。
 */
class TaskGateTest extends TaskTestSupport {

    @Test
    void title_and_assignee_gates() {
        assertThat(code(dispatch(initCookie, "   ", null, null, recvId))).isEqualTo("TASK-1001");
        assertThat(code(dispatch(initCookie, "x".repeat(61), null, null, recvId))).isEqualTo("TASK-1002");
        assertThat(code(dispatch(initCookie, "没人", null, null))).isEqualTo("TASK-1004");
        assertThat(code(dispatch(initCookie, "查无此人", null, null, 999_999L))).isEqualTo("TASK-1005");
        Long[] tooMany = LongStream.rangeClosed(1, 201).boxed().toArray(Long[]::new);
        assertThat(code(dispatch(initCookie, "超员", null, null, tooMany))).isEqualTo("TASK-1016");
        String desc = postAs(initCookie, DISPATCH,
                new TaskDispatchRequest("说明超长", "x".repeat(1001), "1", null, ids(recvId), null));
        assertThat(code(desc)).isEqualTo("TASK-1003");
    }

    @Test
    void dueAt_badFormats_rejected_notSilentlyDropped() {
        for (String bad : List.of("abc", "2026-13-45", "2026-11-05 25:00", "2026/11/05 18:00", "2026-11-05T18:00")) {
            String json = dispatch(initCookie, "坏时间 " + bad, bad, null, recvId);
            assertThat(code(json)).as(bad).isEqualTo("TASK-1006");
        }
        // 控件发出的带秒线上形与分钟形都认
        assertThat(code(dispatch(initCookie, "带秒", dueInDays(3) + ":00", null, recvId))).isEqualTo("OK");
        assertThat(firstRow(dispatch(initCookie, "分钟", dueInDays(3), null, recvId)).get("dueAt")).isEqualTo(dueInDays(3));
    }

    @Test
    void reminder_outOfRange_rejected_1014() {
        String due = dueInDays(3);
        assertThat(code(dispatch(initCookie, "零", due, List.of(rule("1", "0", "3")), recvId))).isEqualTo("TASK-1014");
        assertThat(code(dispatch(initCookie, "超", due, List.of(rule("1", "10000", "3")), recvId))).isEqualTo("TASK-1014");
        assertThat(code(dispatch(initCookie, "单位", due, List.of(rule("1", "1", "9")), recvId))).isEqualTo("TASK-1014");
        assertThat(code(dispatch(initCookie, "位置", due, List.of(rule("x", "1", "3")), recvId))).isEqualTo("TASK-1014");
        assertThat(code(dispatch(initCookie, "空槽", due, List.of(rule("", "", "")), recvId))).isEqualTo("TASK-1014");
    }

    @Test
    void reminderWithoutDue_rejected_1020_whileNullAndEmptyStillAccepted() {
        String json = dispatch(initCookie, "没锚点", null, List.of(rule("1", "1", "3")), recvId);
        assertThat(code(json)).isEqualTo("TASK-1020");
        assertThat(message(json)).isEqualTo("先填期望完成时间才能加提醒规则");
        assertThat(code(dispatch(initCookie, "空串时间", "   ", List.of(rule("2", "30", "1")), recvId)))
                .isEqualTo("TASK-1020");
        assertThat(jdbc.queryForObject("select count(*) from task_main", Integer.class)).isZero();

        // [] = 明确不要提醒, null = 未指定 (无锚点时也没默认可套): 两者照常落库, 行上 dueAt 空串、无计划行
        Map<String, Object> explicit = firstRow(dispatch(initCookie, "明确不要", null, List.of(), recvId));
        assertThat(explicit.get("dueAt")).isEqualTo("");
        assertThat(remindersOf(explicit)).isEmpty();
        Map<String, Object> unspecified = firstRow(dispatch(initCookie, "未指定", null, null, recvId));
        assertThat(remindersOf(unspecified)).isEmpty();
        assertThat(liveReminderCount()).isZero();
    }

    @Test
    void edit_clearingDue_mustClearReminders_1020() {
        String id = idOf(firstRow(dispatch(initCookie, "清时间", dueInDays(3), List.of(rule("1", "1", "3")), recvId)));
        String kept = postAs(initCookie, EDIT, new TaskEditRequest(id, "清时间", null, "1", null, List.of(rule("1", "1", "3"))));
        assertThat(code(kept)).isEqualTo("TASK-1020");
        // 拒了就什么都没动: 原截止与计划行还在
        assertThat(firstRow(tasks(initCookie, "init", "", "")).get("dueAt")).isEqualTo(dueInDays(3));
        assertThat(liveReminderCount()).isEqualTo(1);

        String cleared = postAs(initCookie, EDIT, new TaskEditRequest(id, "清时间", null, "1", "", List.of()));
        assertThat(code(cleared)).isEqualTo("OK");
        assertThat(firstRow(cleared).get("dueAt")).isEqualTo("");
        assertThat(remindersOf(firstRow(cleared))).isEmpty();
        assertThat(liveReminderCount()).isZero();
    }

    @Test
    void dispatch_pastDue_dropsPastReminders_keepsFutureOnes() {
        // 补录: 截止在昨天, 「截止前 1 天」已过不补发, 「截止后 3 天」还在未来照常排
        String yesterday = dueInDays(-1);
        String json = dispatch(initCookie, "补录", yesterday, List.of(rule("1", "1", "3"), rule("2", "3", "3")), recvId);
        assertThat(code(json)).isEqualTo("OK");
        Map<String, Object> row = firstRow(json);
        assertThat(row.get("overdue")).isEqualTo(true);
        assertThat(remindersOf(row)).extracting("text").containsExactly("截止后 3 天");
        assertThat(remindersOf(row).get(0).get("fireAt")).isEqualTo(fireInDays(2));
    }

    @Test
    void target_gates_1007_1017() {
        assertThat(code(postAs(initCookie, EDIT, new TaskEditRequest("999999", "x", null, "1", null, List.of()))))
                .isEqualTo("TASK-1007");
        assertThat(code(postAs(initCookie, COMPLETE, new TaskCompleteRequest("abc", null)))).isEqualTo("TASK-1007");
        assertThat(code(postAs(initCookie, COMPLETE, new TaskCompleteRequest(" ", null)))).isEqualTo("TASK-1017");
        assertThat(code(postAs(initCookie, RETRACT, new TaskRetractRequest(null, null, null)))).isEqualTo("TASK-1017");
        assertThat(code(postAs(initCookie, RETRACT, new TaskRetractRequest(null, "TK-0", null)))).isEqualTo("TASK-1018");
    }
}

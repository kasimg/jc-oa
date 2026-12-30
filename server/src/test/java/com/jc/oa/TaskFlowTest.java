package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.task.dto.TaskCompleteRequest;
import com.jc.oa.task.dto.TaskEditRequest;
import com.jc.oa.task.dto.TaskRetractRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务中心写链全程 (2026-10-31 补, 此前该域零测试): 下发 → 三视图读 → 编辑改期 → 完成 → 单条/整批撤回 →
 * 「全部任务」管理视图。钉的是契约形状与当事人闸, 不碰权限矩阵 (那归 golden-face)。
 *
 * <p>时间全部相对今天取 (3 天后 18:00 截止, 「截止前 1 天」落在 2 天后), 提醒计划行永远在未来 ——
 * TaskFactory 对已过时点的规则直接丢弃 (补录不补发), 写死日期的用例过了那天就会无声变红。</p>
 */
class TaskFlowTest extends TaskTestSupport {

    @Test
    void dispatch_everyAssigneeGetsOwnRow_sharingBatch_withPlannedReminder() {
        String due = dueInDays(3);
        String json = dispatch(initCookie, "整理十月对账单", due, List.of(rule("1", "1", "3")), recvId, mgrId);
        assertThat(code(json)).isEqualTo("OK");

        List<Map<String, Object>> rows = rows(json);
        assertThat(rows).hasSize(2);
        assertThat(rows.stream().map(r -> r.get("batchNo")).distinct()).hasSize(1);
        Map<String, Object> mine = rowOfAssignee(rows, recvId);
        assertThat(mine.get("title")).isEqualTo("整理十月对账单");
        assertThat(mine.get("dueAt")).isEqualTo(due);
        assertThat(mine.get("statusText")).isEqualTo("进行中");
        assertThat(mine.get("priorityText")).isEqualTo("普通");
        assertThat(mine.get("initiatorName")).isEqualTo("任务发起人");
        assertThat(mine.get("assigneeName")).isEqualTo("任务目标人");
        // batchTotal/batchDone 是 long, 经全局 Jackson Long→字符串序列化 (前端 num() 归一)
        assertThat(mine.get("batchTotal")).isEqualTo("2");
        assertThat(mine.get("batchDone")).isEqualTo("0");
        assertThat(mine.get("self")).isEqualTo(false);

        List<Map<String, Object>> reminders = remindersOf(mine);
        assertThat(reminders).hasSize(1);
        assertThat(reminders.get(0).get("text")).isEqualTo("截止前 1 天");
        assertThat(reminders.get(0).get("fireAt")).isEqualTo(fireInDays(2));
        assertThat(reminders.get(0).get("sent")).isEqualTo(false);
        assertThat(liveReminderCount()).isEqualTo(2);
    }

    @Test
    void dispatch_selfTask_flagsSelf_andDateOnlyDueStillEndOfDay() {
        String dateOnly = dueInDays(10).substring(0, 10);
        String json = dispatch(initCookie, "给自己记一条", dateOnly, null, initId);
        assertThat(code(json)).isEqualTo("OK");
        Map<String, Object> row = firstRow(json);
        assertThat(row.get("self")).isEqualTo(true);
        // 只填日期 = 当天 23:59 (前端控件已不会发纯日期, 口径留给 API 兼容)
        assertThat(row.get("dueAt")).isEqualTo(dateOnly + " 23:59");
        // reminders == null = 未指定 → 套默认「截止前 1 天」
        assertThat(remindersOf(row)).extracting("text").containsExactly("截止前 1 天");
    }

    @Test
    void tabs_recvShowsMine_initShowsSent_countsAndKeywordFollow() {
        dispatch(initCookie, "A 对账", dueInDays(3), List.of(), recvId);
        dispatch(initCookie, "B 盘点", null, List.of(), mgrId);

        assertThat(rows(tasks(recvCookie, "recv", "", ""))).extracting("title").containsExactly("A 对账");
        assertThat(rows(tasks(initCookie, "recv", "", ""))).isEmpty();

        String init = tasks(initCookie, "init", "", "");
        assertThat(rows(init)).extracting("title").containsExactlyInAnyOrder("A 对账", "B 盘点");
        assertThat(JsonPath.parse(init).read("$.data.counts.pending", Integer.class)).isEqualTo(2);
        assertThat(JsonPath.parse(init).read("$.data.counts.overdue", Integer.class)).isEqualTo(0);
        assertThat(rows(tasks(initCookie, "init", "", "盘点"))).extracting("title").containsExactly("B 盘点");
        assertThat(rows(tasks(initCookie, "init", "2", ""))).isEmpty();
    }

    @Test
    void edit_onlyInitiator_rewritesDueAndReminders() {
        String id = idOf(firstRow(dispatch(initCookie, "改期", dueInDays(3), List.of(rule("1", "1", "3")), recvId)));
        String denied = postAs(recvCookie, EDIT, new TaskEditRequest(id, "改期", null, "1", dueInDays(3), List.of()));
        assertThat(code(denied)).isEqualTo("TASK-1011");

        String newDue = dueInDays(5);
        String json = postAs(initCookie, EDIT,
                new TaskEditRequest(id, "改期了", "补一句说明", "3", newDue, List.of(rule("2", "30", "1"))));
        assertThat(code(json)).isEqualTo("OK");
        Map<String, Object> row = firstRow(json);
        assertThat(row.get("title")).isEqualTo("改期了");
        assertThat(row.get("description")).isEqualTo("补一句说明");
        assertThat(row.get("dueAt")).isEqualTo(newDue);
        assertThat(row.get("priorityText")).isEqualTo("紧急");
        assertThat(remindersOf(row)).extracting("text").containsExactly("截止后 30 分钟");
        // 旧计划行软删作废, 活着的只剩新的一条
        assertThat(liveReminderCount()).isEqualTo(1);
    }

    @Test
    void complete_onlyAssignee_thenTerminalRejectsEverything() {
        String id = idOf(firstRow(dispatch(initCookie, "完成", dueInDays(3), List.of(rule("1", "1", "3")), recvId)));
        assertThat(code(postAs(initCookie, COMPLETE, new TaskCompleteRequest(id, "x")))).isEqualTo("TASK-1009");

        String json = postAs(recvCookie, COMPLETE, new TaskCompleteRequest(id, " 已补完 "));
        assertThat(code(json)).isEqualTo("OK");
        Map<String, Object> row = firstRow(json);
        assertThat(row.get("statusText")).isEqualTo("已完成");
        assertThat(row.get("completeNote")).isEqualTo("已补完");
        assertThat((String) row.get("completedAt")).isNotBlank();
        // 未发出的计划行随终态作废
        assertThat(remindersOf(row)).isEmpty();

        assertThat(code(postAs(recvCookie, COMPLETE, new TaskCompleteRequest(id, null)))).isEqualTo("TASK-1010");
        assertThat(code(postAs(initCookie, EDIT, new TaskEditRequest(id, "x", null, "1", null, List.of()))))
                .isEqualTo("TASK-1010");
        assertThat(code(postAs(initCookie, RETRACT, new TaskRetractRequest(id, null, null)))).isEqualTo("TASK-1010");
    }

    @Test
    void retract_single_needsInitiator_batchSkipsDoneRows() {
        List<Map<String, Object>> rows = rows(dispatch(initCookie, "一批", dueInDays(3), List.of(), recvId, mgrId));
        String batchNo = (String) rows.get(0).get("batchNo");
        String recvRow = idOf(rowOfAssignee(rows, recvId));
        assertThat(code(postAs(recvCookie, RETRACT, new TaskRetractRequest(recvRow, null, "x")))).isEqualTo("TASK-1008");

        // 目标人先完成一条, 整批撤回只撤进行中的, 已完成原地保留
        assertThat(code(postAs(recvCookie, COMPLETE, new TaskCompleteRequest(recvRow, null)))).isEqualTo("OK");
        String batch = postAs(initCookie, RETRACT, new TaskRetractRequest(null, batchNo, "事情取消了"));
        assertThat(code(batch)).isEqualTo("OK");
        assertThat(rows(batch)).extracting("statusText").containsExactlyInAnyOrder("已完成", "已撤回");
        Map<String, Object> retracted = rowOfAssignee(rows(batch), mgrId);
        assertThat(retracted.get("retractReason")).isEqualTo("事情取消了");
        assertThat((String) retracted.get("retractedAt")).isNotBlank();
        assertThat(retracted.get("batchDone")).isEqualTo("1");

        // 再撤一次: 这批已无进行中
        assertThat(code(postAs(initCookie, RETRACT, new TaskRetractRequest(null, batchNo, null)))).isEqualTo("TASK-1018");
    }

    @Test
    void retract_singleRunning_marksRetracted_andVoidsReminders() {
        String id = idOf(firstRow(dispatch(initCookie, "单撤", dueInDays(3), List.of(rule("1", "2", "2")), recvId)));
        String json = postAs(initCookie, RETRACT, new TaskRetractRequest(id, null, null));
        assertThat(code(json)).isEqualTo("OK");
        assertThat(firstRow(json).get("statusText")).isEqualTo("已撤回");
        assertThat(firstRow(json).get("retractReason")).isEqualTo("");
        assertThat(remindersOf(firstRow(json))).isEmpty();
        assertThat(rows(tasks(recvCookie, "recv", "3", ""))).extracting("title").containsExactly("单撤");
    }

    @Test
    void allTab_needsManagePoint_badFilterRejected() {
        dispatch(initCookie, "全部可见", null, List.of(), recvId);
        assertThat(code(tasks(recvCookie, "all", "", ""))).isEqualTo("TASK-1015");
        String all = tasks(mgrCookie, "all", "", "");
        assertThat(code(all)).isEqualTo("OK");
        assertThat(rows(all)).extracting("title").contains("全部可见");
        assertThat(code(tasks(initCookie, "recv", "9", ""))).isEqualTo("TASK-1019");
        assertThat(code(tasks(initCookie, "nope", "", ""))).isEqualTo("TASK-1019");
    }
}

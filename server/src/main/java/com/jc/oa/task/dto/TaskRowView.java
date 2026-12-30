package com.jc.oa.task.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.task.TaskConstants;
import java.util.List;

/**
 * GET /api/tasks 行 View (任务中心列表/详情/写后回显同一形状)。
 *
 * <p>到期推导态 {@link #overdue} / {@link #dueSoon} 是<b>查询现算</b>不是落库态 ——
 * 前端只按布尔上色排序, 不自己拿 dueAt 和时间比 (时区与「23:59 口径」只在服务端一处)。
 * {@link #self} = 发起人 = 目标人 (自记任务), 前端只做「我给自己」的标签, 不切分支逻辑。
 * {@link #batchNo}/{@link #batchTotal}/{@link #batchDone} 支撑「这批 3/8 已完成」折叠头;
 * 单人任务 batchTotal=1。</p>
 *
 * <p>本域无敏感字段, fieldAcl[task] 零登记 —— @JsonFilter/@PolicyKey 仍双挂:
 * 「@PolicyKey × dto 包必带 filter」钉 + 读键归属声明 (ArchUnit), filter 回调恒放行。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {TaskConstants.READ_KEY})
public record TaskRowView(
        Long id,
        String title,
        String description,
        Integer priority,
        String priorityText,
        Long initiatorId,
        String initiatorName,
        Long assigneeId,
        String assigneeName,
        String assigneeDept,
        String dueAt,
        Integer status,
        String statusText,
        String completedAt,
        String completeNote,
        String retractedAt,
        String retractReason,
        String createdAt,
        Boolean overdue,
        Boolean dueSoon,
        Boolean self,
        String batchNo,
        Long batchTotal,
        Long batchDone,
        List<TaskReminderView> reminders) {
}

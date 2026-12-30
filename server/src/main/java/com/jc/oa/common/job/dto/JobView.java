package com.jc.oa.common.job.dto;

import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务管理面视图 (2026-11-14 定时任务刀)。
 * 全部 record 嵌套在本类内 (顶层 *View record 必须住 dto/ 包, 嵌套豁免 —— 红线 16b)。
 * 时间字段用 LocalDateTime, 序列化格式走 JacksonConfig 全局口径。
 */
public final class JobView {

    private JobView() {
    }

    /** 列表行: 任务定义 + 下次/上次执行 */
    public record Row(Long id, String jobKey, String name, String description, String cron, Boolean enabled,
            String params, LocalDateTime nextFireTime, LocalDateTime lastFireTime, String lastStatus) {

        public static Row of(SysJobEntity entity) {
            return new Row(entity.getId(), entity.getJobKey(), entity.getName(), entity.getDescription(),
                    entity.getCron(), entity.getEnabled(), entity.getParams(), entity.getNextFireTime(),
                    entity.getLastFireTime(), entity.getLastStatus());
        }
    }

    /** 列表壳 */
    public record ListResult(List<Row> rows) {
    }

    /** 执行历史行 */
    public record RunRow(Long id, String triggerType, String status, LocalDateTime startedAt, Integer durationMs,
            String errorBrief) {

        public static RunRow of(SysJobRunEntity entity) {
            return new RunRow(entity.getId(), entity.getTriggerType(), entity.getStatus(), entity.getStartedAt(),
                    entity.getDurationMs(), entity.getErrorBrief());
        }
    }

    /** 执行历史壳 */
    public record RunListResult(List<RunRow> rows) {
    }
}

package com.jc.oa.common.job.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 定时任务执行流水 (V260 sys_job_run, append-only)。
 * 每任务留最近 100 条 (保留期治理, 红线 18 点名例外见迁移头注); 只 insert 不 update。
 */
@Getter
@Setter
@TableName("sys_job_run")
public class SysJobRunEntity extends AppendOnlyEntity {

    private Long jobId;

    /** schedule 定时 / manual 手动 */
    private String triggerType;

    /** success / fail / skipped / missed */
    private String status;

    private LocalDateTime startedAt;

    private Integer durationMs;

    /** 失败摘要 (截断), 完整栈走日志 */
    private String errorBrief;
}

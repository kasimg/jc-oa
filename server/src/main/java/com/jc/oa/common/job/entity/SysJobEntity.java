package com.jc.oa.common.job.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 定时任务定义 (V260 sys_job, 2026-11-14 定时任务刀)。
 * 扫描器模式: 引擎每分钟扫 next_fire_time <= now 且 enabled 的行, 配置改动下轮生效。
 */
@Getter
@Setter
@TableName(value = "sys_job", autoResultMap = true)
public class SysJobEntity extends BaseEntity {

    /** 唯一键 = JobHandler.key() (未删行内唯一) */
    private String jobKey;

    private String name;

    private String description;

    /** Spring CronExpression 6 位含秒 */
    private String cron;

    private Boolean enabled;

    /** 任务参数 jsonb; 形状由该 key 的 JobHandler.paramsType() 定义 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String params;

    /** 下次触发时刻; null = 待引擎首轮初始化 (不执行, 只算下一未来点) */
    private LocalDateTime nextFireTime;

    private LocalDateTime lastFireTime;

    /** 上次执行结果 (success/fail/skipped/missed), 仅展示用 */
    private String lastStatus;
}

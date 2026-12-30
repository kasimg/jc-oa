package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 月度量结 (V219 base_task_settle; V233 去金额化): 任务负责人手动点结, (task_id, ym) 唯一;
 * 点结 = 当月量定稿 (薪酬闸依据, 点结后该月日报禁改); 同月重结 = 覆盖重算,
 * 跨月后早期月份不可再动。行为留痕见 base_task_settle_log (append-only 快照)。
 * <p>D 刀薪酬域事实接口形态: 人×月×项目×单位×超量值 = 本表 (定稿标记) →
 * base_task_settle_row.over_qty × 本表 task_id → base_task (project_id + 计价组合)。</p>
 */
@Getter
@Setter
@TableName("base_task_settle")
public class BaseTaskSettleEntity extends BaseEntity {

    /** 任务 id (base_task) */
    private Long taskId;

    /** 结算月份「yyyy-MM」 */
    private String ym;

    /** 点结人账号 id */
    private Long settledBy;

    /** 点结人姓名快照 */
    private String settledName;

    /** 点结时刻 */
    private LocalDateTime settledAt;
}

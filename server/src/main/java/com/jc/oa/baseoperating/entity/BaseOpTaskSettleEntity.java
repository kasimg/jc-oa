package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地经营任务按月独立量结版本 (V457 base_op_task_settle):
 * 支持随时解锁与重结追加新版本 (version_no = 1, 2, ...),
 * 历次版本及解锁记录永久保留, 后月已结不阻断前月解锁重结。
 */
@Getter
@Setter
@TableName("base_op_task_settle")
public class BaseOpTaskSettleEntity extends BaseEntity {

    /** 基地经营任务 id (base_task.id) */
    private Long taskId;

    /** 结算月份「yyyy-MM」 */
    private String ym;

    /** 版本号 (同任务同月从 1 递增) */
    private Integer versionNo;

    /** 状态: ACTIVE 生效中 / UNLOCKED 已解锁 */
    private String status;

    /** 当月全部日报原始产量合计快照 */
    private BigDecimal totalQty;

    /** 量结操作人账号 id */
    private Long settledBy;

    /** 量结操作人姓名快照 */
    private String settledName;

    /** 量结时间 */
    private LocalDateTime settledAt;

    /** 解锁操作人账号 id */
    private Long unlockedBy;

    /** 解锁操作人姓名快照 */
    private String unlockedName;

    /** 解锁时间 */
    private LocalDateTime unlockedAt;

    /** 解锁原因 */
    private String unlockReason;
}

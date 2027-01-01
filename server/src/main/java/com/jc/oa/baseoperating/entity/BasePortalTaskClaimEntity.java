package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地门户任务领取记录实体（V490 base_portal_task_claim）：
 * 去班组化，一次领取记录领取日期，任务期间持续有效；
 * 由 (zone=2, base_id, task_id, claimer_user_id) 有效局部唯一索引保障幂等。
 */
@Getter
@Setter
@TableName("base_portal_task_claim")
public class BasePortalTaskClaimEntity extends BaseEntity {

    /** 隔离区编码（固定 2 = 基地经营） */
    private Integer zone;

    /** 所属基地 id */
    private Long baseId;

    /** 关联 base_task.id */
    private Long taskId;

    /** 领取员工/用户 id */
    private Long claimerUserId;

    /** 领取日期（任务期间持续有效） */
    private LocalDate claimDate;

    /** 领取审批状态：pending / approved / rejected */
    private String claimStatus;

    /** 是否有效占坑 */
    private Boolean activeFlag;

    /** 驳回原因 */
    private String rejectReason;

    /** 审批人用户 ID */
    private Long approvedBy;

    /** 审批时间 */
    private LocalDateTime approvedAt;
}

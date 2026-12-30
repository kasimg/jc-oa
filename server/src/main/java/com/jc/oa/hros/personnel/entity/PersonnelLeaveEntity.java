package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 离职单 (V102 hros_employee_leave)。
 * 申请 (员工 1/2 → 3) 与确认 (3 → 4) 两动作两段留痕; 确认要求 leave_date 已到 (PER-1026,
 * 有意偏离原站「未到日期点确认也成功、等日期驱动跑批」的静默口径)。
 */
@Getter
@Setter
@TableName("hros_employee_leave")
public class PersonnelLeaveEntity extends BaseEntity {

    private Long employeeId;

    /** 离职类型枚举码 1~6 (LeaveTypeEnum) */
    private Integer leaveType;

    /** 离职原因枚举码 {1,2,3,41,42,43,44} (LeaveReasonEnum, 探测 leave_reason/list 全量) */
    private Integer leaveReason;

    /** 原因补充说明 */
    private String leaveReasonDesc;

    /** 离职申请日期 */
    private LocalDate applyDate;

    /** 最后工作日 */
    private LocalDate leaveDate;

    /** 0 待确认 / 1 已确认 / 2 已撤销 (PersonnelConstants.LEAVE_*) */
    private Integer confirmStatus;

    /** 确认时刻 */
    private LocalDateTime confirmedAt;

    /** 发起前在职状态 (撤销时回滚目标) */
    private Integer beforeStatus;

    /** 撤销时刻 */
    private LocalDateTime cancelledAt;

    /** 撤销原因 */
    private String cancelReason;

    /** 关联审批单 id (可空; P2 审批发起, 纯展示不闸) */
    private Long approvalFormId;

    private String remark;
}

package com.jc.oa.hros.approval;

/**
 * 离职发起载荷常量 (刀⑤; ApprovalConstants 已满 300 行, 同域第二 Constants 先例):
 * ext 键与服务器权威值/长度上限 —— 审批域写入, 人事域回写消费同字面量。
 */
public final class ApprovalResignTexts {

    /** 离职员工 (hros_employee.id; 服务器权威写入, 客户端传他人一律拒) */
    public static final String EXT_KEY_EMPLOYEE_ID = "employeeId";
    /** 离职类型 (LeaveTypeEnum 1~6; 本人发起恒 1 主动) */
    public static final String EXT_KEY_LEAVE_TYPE = "leaveType";
    /** 离职原因类别 (LeaveReasonEnum; 本人发起不写, 空 = 未记类别) */
    public static final String EXT_KEY_LEAVE_REASON = "leaveReason";
    /** 离职原因文字 (进离职单 leave_reason_desc, ≤200 字) */
    public static final String EXT_KEY_LEAVE_REASON_DESC = "leaveReasonDesc";
    /** 离职备注 (进离职单 remark) */
    public static final String EXT_KEY_REMARK = "remark";

    /** 离职类型「主动」(LeaveTypeEnum.VOLUNTARY; 本域只按数值消费) */
    public static final int LEAVE_TYPE_VOLUNTARY = 1;
    /** 原因文字上限 (D37, 与离职单列 VARCHAR(200) 同宽) */
    public static final int REASON_DESC_MAX = 200;

    private ApprovalResignTexts() {
    }
}
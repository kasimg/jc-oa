package com.jc.oa.hros.personnel;

/**
 * 人事流程层文案单源 (红线 C21: 中文长句不留散落字面量)。
 * 覆盖人事动态句式 / 批量动作 tips / 异动与离职行内容拼装 / 回收站与日巡日志。
 */
public final class PersonnelFlowTexts {

    // ==== 人事动态句式 (插入 hros_emp_history.content) ====
    public static final String HISTORY_ENTRY = "%s于%s办理了入职";
    public static final String HISTORY_FORMAL = "%s已转正，转正日期：%s";
    public static final String HISTORY_LEAVE_APPLY = "%s提出了离职，离职日期：%s";
    public static final String HISTORY_LEAVE_CONFIRM = "%s已办理离职，离职日期：%s";
    public static final String HISTORY_LEAVE_REVOKE = "%s撤销了离职申请";
    public static final String HISTORY_TRANSFER = "%s于%s办理%s，%s";
    public static final String HISTORY_TRANSFER_REASON = "，异动原因：%s";
    public static final String HISTORY_TRANSFER_APPLY = "%s提交了%s申请，生效日期：%s";
    public static final String HISTORY_TRANSFER_CANCEL = "%s撤销了%s申请";
    public static final String HISTORY_DELETE = "%s被移入员工回收站";
    public static final String HISTORY_RESTORE = "%s已从回收站还原";
    public static final String HISTORY_ENTRY_FORM = "%s提交了入职登记表";
    public static final String HISTORY_FORMAL_APPLY = "%s提交了转正审批，转正日期：%s";
    public static final String HISTORY_REMARK = "备注：%s";

    // ==== 员工详情深链 (原站 emp_detail_url 口径) ====
    public static final String HISTORY_URL_TEMPLATE = "ehr://employee/detail/%s";

    // ==== 异动内容拼装 (old/new 成对句; 缺失维名折「无」) ====
    public static final String DEP_CHANGE = "部门由%s变更为%s";
    public static final String POSITION_CHANGE = "岗位由%s变更为%s";
    public static final String LEVEL_CHANGE = "职级由%s变更为%s";
    public static final String CHANGE_JOINER = "，";
    public static final String EMPTY_NAME = "无";
    public static final String WORK_AGE_TEMPLATE = "%d天";
    public static final String TASK_NUMBER_TEMPLATE = "TR%s";
    public static final String DEFAULT_CANCEL_REASON = "撤销异动";
    public static final String DEFAULT_LEAVE_CANCEL_REASON = "撤销离职";

    // ==== 批量动作 tips (原站文案口径) ====
    public static final String TIP_CONFIRM_ENTRY = "确认入职完成";
    public static final String TIP_BATCH_DELETE = "批量删除成功";
    public static final String TIP_CANCEL_TRANSFER = "撤销员工异动任务成功";
    public static final String TIP_REVOKE_LEAVE = "撤销离职成功";
    public static final String TIP_CANCEL_LEAVE = "放弃离职成功";
    public static final String TIP_BATCH_LEAVE = "批量离职完成";
    public static final String TIP_BATCH_FORMAL = "批量转正完成";
    public static final String TIP_DELETE = "删除员工成功";
    public static final String TIP_RESTORE = "员工已还原";
    public static final String TIP_BATCH_FORMAL_EMPTY = "没有可转正的试用期员工";

    // ==== 批量动作逐行错误 / 回收站行/还原错误 ====
    public static final String BATCH_ROW_FAILED = "%s：%s";
    public static final String RESTORE_MISSING = "员工「%s」不存在或已还原";
    public static final String RESTORE_ERROR_JOINER = "；";
    public static final String RECYCLE_EMPTY_ERROR = "";

    // ==== 日巡日志 ====
    public static final String LOG_SWEEP = "人事日巡: 到期离职转出 {} 人, 回收站物理清理 {} 条";
    public static final String LOG_ROW_FAILED = "人事流程行处理失败，员工 id {}";

    // ==== 离职原因字典分组 ====
    public static final String LEAVE_REASON_GROUP_VOLUNTARY = "主动离职";
    public static final String LEAVE_REASON_GROUP_PASSIVE = "被动离职";
    public static final String LEAVE_REASON_GROUP_RETIRE = "退休";
    public static final String LEAVE_REASON_GROUP_ABNORMAL = "非正常离职";
    public static final String LEAVE_REASON_GROUP_AUTO = "自动离职";

    // ==== 人事单据审批事由 (P2 审批发起; startDate = 单据关键日) ====
    public static final String APPROVAL_REASON_FORMAL = "%s转正审批，拟定转正日期 %s";
    public static final String APPROVAL_REASON_LEAVE = "%s离职审批，最后工作日 %s";
    public static final String APPROVAL_REASON_TRANSFER = "%s%s审批，生效日期 %s";
    public static final String APPROVAL_REASON_HIRE = "%s入职审批，入职日期 %s";

    // ==== 人事审批回写日志 (2026-11-04 联动刀: 四型全自动生效, 强一致; 离职 V162 试点收拢) ====
    public static final String LOG_RESIGN_LINKED_SKIP = "离职审批回写: 单 {} 已挂离职单 (人事侧发起路径), 幂等跳过";
    public static final String LOG_RESIGN_NO_EMPLOYEE = "离职审批回写: 单 {} ext 缺 employeeId (独立发起未带员工), 跳过建单";
    public static final String LOG_RESIGN_NO_DATE = "离职审批回写: 单 {} 缺最后工作日 (startDate), 跳过建单";
    public static final String LOG_RESIGN_DEFAULTS = "离职审批回写: 单 {} ext 离职类型/原因缺省, 按默认 (1 主动离职 / 19 自动离职) 建单";
    public static final String LOG_RESIGN_WRITE_BACK = "离职审批回写: 单 {} 通过, 已自动建待确认离职单 {}";
    public static final String LOG_HIRE_WRITEBACK = "录用审批回写: 单 {} 通过, 员工 {} 已确认入职 (入职日 {})";
    public static final String LOG_HIRE_NO_EMPLOYEE = "录用审批回写: 单 {} ext 缺 employeeId (未关联员工), 跳过";
    public static final String LOG_HIRE_NO_DATE = "录用审批回写: 单 {} 无入职日 (事件 startDate 与档案 hireDate 皆空), 跳过";
    public static final String LOG_FORMAL_WRITEBACK = "转正审批回写: 单 {} 通过, 员工 {} 已转正 (转正日 {})";
    public static final String LOG_FORMAL_NO_TARGET = "转正审批回写: 单 {} 无在途转正单且 ext 缺 employeeId, 跳过";
    public static final String LOG_TRANSFER_WRITEBACK = "异动审批回写: 单 {} 通过, 异动单 {} 已生效";
    public static final String LOG_TRANSFER_NO_SLIP = "异动审批回写: 单 {} 无在途异动单 (独立发起无单据), 跳过";

    // ==== 离职账号联动日志 (2026-11-04 联动刀: 终态停账号+清会话, 撤销恢复) ====
    public static final String LOG_ACCOUNT_DISABLE = "离职账号联动: 员工 {} 账号已停用";
    public static final String LOG_ACCOUNT_ENABLE = "离职撤销账号联动: 员工 {} 账号已恢复";
    public static final String LOG_ACCOUNT_SESSION_PURGED = "离职账号联动: 已清除账号 {} 在途会话 {} 个";
    public static final String LOG_ACCOUNT_NO_BINDING = "离职账号联动: 员工 {} 未绑定登录账号, 跳过";

    private PersonnelFlowTexts() {
    }
}

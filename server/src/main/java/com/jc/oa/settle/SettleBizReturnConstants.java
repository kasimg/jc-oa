package com.jc.oa.settle;

/** 商务退回 (跨节点批量退回在途结算申请) 共享常量: 上限、结果态、逐项阻断码与固定文案。 */
public final class SettleBizReturnConstants {

    /** 单批业务条目上限 */
    public static final int BATCH_MAX = 200;
    /** 退回原因最大长度 (与 AI REMARK_MAX 同档) */
    public static final int REASON_MAX = 500;

    /** 整批结果态 */
    public static final String RESULT_ALL_SUCCESS = "ALL_SUCCESS";
    public static final String RESULT_PARTIAL_SUCCESS = "PARTIAL_SUCCESS";
    public static final String RESULT_ALL_SKIPPED = "ALL_SKIPPED";

    /** 逐项阻断/跳过码 */
    public static final String BLOCK_NOT_FOUND = "NOT_FOUND";
    public static final String BLOCK_BAD_STATE = "BAD_STATE";
    public static final String BLOCK_SNAPSHOT_MISMATCH = "SNAPSHOT_MISMATCH";
    public static final String BLOCK_SETTLED_FIN_REJECT = "SETTLED_FIN_REJECT";
    public static final String BLOCK_BOUND_ACTIVE_BILL = "BOUND_ACTIVE_BILL";
    public static final String BLOCK_REASON_REQUIRED = "REASON_REQUIRED";
    public static final String BLOCK_NEED_COMMUNICATION = "NEED_COMMUNICATION";
    public static final String BLOCK_FORBIDDEN = "FORBIDDEN";

    /** 固定文案 (逐字测试断言用) */
    public static final String MSG_NOT_FOUND = "结算申请不存在或不可见";
    public static final String MSG_BAD_STATE = "当前状态不允许商务退回（仅待商务审批、待供应商确认、待总经办审批、待财务审批可退）";
    public static final String MSG_BATCH_INCONSISTENT = "同一批次状态或版本不一致，无法整批处理";
    public static final String MSG_SNAPSHOT_MISMATCH = "快照不匹配：申请状态或版本号已变化，请重新预检";
    public static final String MSG_SETTLED_FIN_REJECT = "已结算申请须由财务执行已结算后驳回";
    public static final String MSG_BOUND_ACTIVE_BILL = "已挂在用结算单，请先由财务作废结算单后再由财务驳回";
    public static final String MSG_REASON_REQUIRED = "退回原因必填";
    public static final String MSG_NEED_COMMUNICATION = "需显式确认已与供应商沟通";
    public static final String MSG_FORBIDDEN = "仅该项目商务负责人可执行商务退回";

    /** 已与供应商沟通的留痕标识 (拼在退回原因后) */
    public static final String COMMUNICATED_NOTE_SUFFIX = "；已与供应商沟通";

    private SettleBizReturnConstants() {
    }
}

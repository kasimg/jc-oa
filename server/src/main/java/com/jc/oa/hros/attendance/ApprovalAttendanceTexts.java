package com.jc.oa.hros.attendance;

/**
 * 考勤×审批回写链路文案单源 (V145 刀2): 日志模板与补卡 ext 键名收编
 * (红线 C21 字面量收编; 与 approval ApprovalConstants 分域分立防跨域耦合)。
 */
public final class ApprovalAttendanceTexts {

    // ==== 补卡 ext JSON 键 (与 approval 节点扩展契约同形, 两域各自常量) ====
    public static final String KEY_WORK_DATE = "workDate";
    public static final String KEY_PUNCH_TYPE = "punchType";
    public static final String KEY_PUNCHED_AT = "punchedAt";
    public static final String KEY_STAGE_NO = "stageNo";

    // ==== 回写日志模板 ====
    public static final String LOG_FOLLOWUP_OVERTIME =
            "审批通过回写: 加班单 {} 已入读时派生口径 (月报), 无需写侧动作";
    public static final String LOG_FOLLOWUP_DEFERRED =
            "审批通过回写: 单 {} 类型 {} 刀3/刀4 接线, 暂忽略";
    public static final String LOG_LEAVE_NO_BRIDGE =
            "审批通过回写: 请假单 {} 申请人未桥接员工, 跳过扣减";
    public static final String LOG_PATCH_CARD_EXT_MISSING =
            "审批通过回写: 补卡单 {} ext 缺必填字段, 跳过补流水";
    public static final String LOG_PATCH_CARD_TYPE_INVALID =
            "审批通过回写: 补卡单 {} punchType 非法, 跳过补流水";
    public static final String LOG_PATCH_CARD_TIME_INVALID =
            "审批通过回写: 补卡单 {} punchedAt 格式非法, 跳过补流水";
    public static final String LOG_PATCH_CARD_DONE =
            "审批通过回写: 补卡单 {} 已补流水并重算 {} 日结与月报";
    public static final String REMARK_LEAVE_DEDUCT = "请假审批扣减";
    public static final String LOG_CANCEL_NO_ORIGIN =
            "审批通过回写: 销假单 {} ext.originFormId 缺失, 跳过回滚";
    public static final String LOG_CANCEL_ROLLED =
            "审批通过回写: 销假单 {} 已撤销原单 {} (回滚扣减流水 {} 笔, 重算原区间日结)";
    public static final String LOG_EXCHANGE_EXT_MISSING =
            "审批通过回写: 调换班单 {} ext 缺必填字段, 跳过改排班";
    public static final String LOG_EXCHANGE_DONE =
            "审批通过回写: 调换班单 {} 已改排班 {} 并重算当日";
    public static final String LOG_MONTH_CONFIRMED_SKIP =
            "审批通过回写: 员工 {} {} 考勤已确认, 跳过月报重算 (管理端取消确认后手动补齐)";
    public static final String LOG_NO_GROUP_SKIP =
            "审批通过回写: 员工 {} 未加入考勤组, 跳过日结重算";
    public static final String LOG_EXCHANGE_NO_GROUP =
            "审批通过回写: 调换班单 {} 申请人未加入考勤组, 无排班可改, 跳过";

    // ==== 自助试算防呆 (2026-11-07 域边界从严刀自持: 与 approval ApprovalConstants.TEXT_DURATION_RANGE 同句, 两域各自常量) ====
    public static final String TEXT_DURATION_RANGE = "起止日期超出可折算范围";

    private ApprovalAttendanceTexts() {
    }
}

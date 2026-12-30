package com.jc.oa.task;

import com.jc.oa.common.web.ErrorCode;

/**
 * 任务中心域错误码 (TASK-1001~1020): GET /api/tasks 与四写端点 (/api/task/dispatch|edit|
 * complete|retract) 的业务失败面。HTTP 恒 200, 业务失败走 envelope code。
 *
 * <p>「谁的活」类拒绝 (只有发起人能撤回/编辑、只有目标人能完成) 走本域码而非 AUTH-403 ——
 * 当事人身份是可说清的业务约束, 照结算单退回/驳回同族口径; 功能点缺失面 (「全部任务」视图)
 * 也走本域码, 前端据码切到「我收到的」而非整页报错。</p>
 */
public enum TaskErrorCode implements ErrorCode {

    /** TASK-1001 标题留空 */
    TITLE_EMPTY("TASK-1001", "任务标题不能为空"),

    /** TASK-1002 标题超长 (V188 列宽 60 同源) */
    TITLE_TOO_LONG("TASK-1002", "任务标题不能超过 {} 字"),

    /** TASK-1003 说明超长 (V188 列宽 1000 同源) */
    DESC_TOO_LONG("TASK-1003", "任务说明不能超过 {} 字"),

    /** TASK-1004 一个目标人都没选 */
    ASSIGNEE_EMPTY("TASK-1004", "请至少选择一个任务目标人"),

    /** TASK-1005 目标号已删/已停用/不存在 */
    ASSIGNEE_UNAVAILABLE("TASK-1005", "任务目标人不存在或已停用, 请重新选择"),

    /** TASK-1006 期望完成时间解析失败 */
    DUE_BAD("TASK-1006", "期望完成时间格式不正确 (应为 yyyy-MM-dd 或 yyyy-MM-dd HH:mm)"),

    /** TASK-1007 任务行定位不到 (已删/不存在) */
    NOT_FOUND("TASK-1007", "任务不存在或已删除"),

    /** TASK-1008 非发起人撤回 */
    NOT_INITIATOR("TASK-1008", "只有发起人可以撤回任务"),

    /** TASK-1009 非目标人完成 */
    NOT_ASSIGNEE("TASK-1009", "只有任务目标人可以标记完成"),

    /** TASK-1010 已完成/已撤回的任务不能动作 */
    NOT_RUNNING("TASK-1010", "任务已结束, 不能再操作"),

    /** TASK-1011 非发起人编辑 */
    ONLY_INITIATOR_EDIT("TASK-1011", "只有发起人可以修改任务"),

    /** TASK-1012 完成备注超长 (V188 列宽 500 同源) */
    NOTE_TOO_LONG("TASK-1012", "完成备注不能超过 {} 字"),

    /** TASK-1013 撤回原因超长 (V188 列宽 200 同源) */
    REASON_TOO_LONG("TASK-1013", "撤回原因不能超过 {} 字"),

    /** TASK-1014 提醒规则值域外 (位置/数量/单位) */
    REMINDER_BAD("TASK-1014", "提醒规则不正确 (提前/截止后, 1~9999 分钟/小时/天)"),

    /** TASK-1015 「全部任务」视图未授权 */
    MANAGE_DENIED("TASK-1015", "没有查看全部任务的权限, 请联系管理员在权限页发放"),

    /** TASK-1016 单次下发人数超上限 */
    DISPATCH_TOO_MANY("TASK-1016", "单次下发最多 {} 人"),

    /** TASK-1017 一个目标行参数都没有 (既无 id 也无 batchNo) */
    TARGET_EMPTY("TASK-1017", "请指定要操作的任务"),

    /** TASK-1018 整批撤回时该批次已无进行中的任务 */
    BATCH_EMPTY("TASK-1018", "该批次没有可撤回的任务"),

    /** TASK-1019 视图/状态筛选项不认识 */
    FILTER_BAD("TASK-1019", "任务视图参数不正确"),

    /** TASK-1020 给了提醒规则却没有期望完成时间 (提醒没有锚点; 静默丢弃会让用户以为提醒已设) */
    REMINDER_NO_DUE("TASK-1020", "先填期望完成时间才能加提醒规则");

    private final String code;
    private final String message;

    TaskErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}

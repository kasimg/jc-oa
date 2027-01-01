package com.jc.oa.report;

import com.jc.oa.common.web.ErrorCode;

/**
 * 工作汇报域错误码 (REPORT-1001~1010): GET /api/work-report 与两写端点
 * (/api/work-report/submit|receiver-cfg) 的业务失败面。HTTP 恒 200, 业务失败走 envelope code。
 *
 * <p>「只能交当期」不需要错误码 —— 提交端点不收日期参数, 周期由服务端按当下时刻解析
 * (交错周期这条暗道从一开始就不留); 功能点缺失面 (全员统计) 走本域码, 前端据码隐藏页签。</p>
 */
public enum ReportErrorCode implements ErrorCode {

    /** REPORT-1001 今日工作留空 */
    TODAY_EMPTY("REPORT-1001", "今日工作不能为空"),

    /** REPORT-1002 文本超长 (今日工作/明日计划/其他事项共用; 闸值 2000 与 Constants 同源) */
    TEXT_TOO_LONG("REPORT-1002", "{}不能超过 {} 字"),

    /** REPORT-1003 一个汇报对象都没选 */
    RECEIVER_EMPTY("REPORT-1003", "请至少选择一个汇报对象"),

    /** REPORT-1004 汇报对象超上限 */
    RECEIVER_TOO_MANY("REPORT-1004", "汇报对象最多 {} 人"),

    /** REPORT-1005 汇报对象已删/已停用/不存在 */
    RECEIVER_UNAVAILABLE("REPORT-1005", "汇报对象不存在或已停用, 请重新选择"),

    /** REPORT-1006 附件超上限 */
    ATTACH_TOO_MANY("REPORT-1006", "附件最多 {} 个"),

    /** REPORT-1007 视图/月份参数不认识 */
    FILTER_BAD("REPORT-1007", "查询参数不正确 (视图或月份)"),

    /** REPORT-1009 周期配置值不合法 (sys_config 脏值; 缺行/空白回落默认, 形状非法即炸 —— 口径错比静默漂移更早暴露) */
    PERIOD_BAD("REPORT-1009", "工作汇报周期配置不正确 (应为 HH:mm)"),

    /** REPORT-1010 附件项缺存储路径 (没走上传口直提表单) */
    ATTACH_PATH_EMPTY("REPORT-1010", "附件未上传成功, 请重新添加"),

    // ==== 日报结算 (REPORT-1011~1019) ====

    /** REPORT-1011 当月只能预览, 不能确认 */
    SETTLE_CURRENT_MONTH("REPORT-1011", "当月只能预览，不能确认"),

    /** REPORT-1012 早于起算月不结算 */
    SETTLE_BEFORE_START("REPORT-1012", "该月早于日报结算起算月（{}），不结算"),

    /** REPORT-1013 已确认的月份先取消确认 */
    SETTLE_CONFIRMED("REPORT-1013", "该月日报结算已确认，请先取消确认"),

    /** REPORT-1014 还有窗口未判定, 确认被拒 (列人/日期) */
    SETTLE_WINDOW_OPEN("REPORT-1014", "还有窗口没判定，不能确认：{}。请等窗口结束或先排班后重算"),

    /** REPORT-1015 微调原因必填 */
    SETTLE_REASON_REQUIRED("REPORT-1015", "请填写微调原因"),

    /** REPORT-1016 月度单已锁定, 结算不可取消确认 */
    SETTLE_MONTHLY_LOCKED("REPORT-1016", "该月月度计薪单已确认锁定，请先解锁月度单再取消确认"),

    /** REPORT-1017 不能结算未来月份 */
    SETTLE_FUTURE_MONTH("REPORT-1017", "不能结算未来月份"),

    /** REPORT-1018 结算行不存在 */
    SETTLE_ROW_NOT_FOUND("REPORT-1018", "日报结算行不存在或已删除"),

    /** REPORT-1019 无日报结算查看权限 */
    SETTLE_DENIED("REPORT-1019", "没有查看日报结算的权限，请联系管理员在权限页发放"),

    // ==== 全员/部门汇报与白名单 (REPORT-1020~1025) ====

    /** REPORT-1020 无全员汇报查看权限 */
    VIEW_ALL_DENIED("REPORT-1020", "没有查看全员工作汇报的权限"),

    /** REPORT-1021 无部门汇报查看权限 (角色未分配该权限点) */
    DEPT_VIEW_DENIED("REPORT-1021", "没有查看部门工作汇报的权限"),

    /** REPORT-1022 无工作汇报白名单管理权限 */
    WHITELIST_DENIED("REPORT-1022", "没有管理工作汇报白名单的权限"),

    /** REPORT-1023 白名单目标员工不存在或已离职 */
    WHITELIST_EMPLOYEE_BAD("REPORT-1023", "员工不存在或已离职，无法加入白名单"),

    /** REPORT-1024 员工已在白名单 */
    WHITELIST_EXISTS("REPORT-1024", "该员工已在工作汇报白名单中"),

    /** REPORT-1025 白名单记录不存在或已移除 */
    WHITELIST_MISSING("REPORT-1025", "该员工不在工作汇报白名单中"),

    /** REPORT-1026 日报结算未选择考勤组 */
    SETTLE_GROUP_REQUIRED("REPORT-1026", "请选择考勤组"),

    /** REPORT-1027 日报结算考勤组不存在或已删除 */
    SETTLE_GROUP_NOT_FOUND("REPORT-1027", "考勤组不存在或已删除");

    private final String code;
    private final String message;

    ReportErrorCode(String code, String message) {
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

package com.jc.oa.hros.payroll;

import com.jc.oa.common.web.ErrorCode;

/**
 * 基地项目绩效规则与对账快照错误码 (SAL-1145~1150, V465 ticket 08).
 */
public enum PayrollBasePerfErrorCode implements ErrorCode {

    /** 绩效规则周期类型非法 */
    PERF_RULE_CYCLE_INVALID("SAL-1145", "绩效核算周期须为按日(DAILY)或按月(MONTHLY)"),
    /** 绩效规则参数非法 */
    PERF_RULE_PARAM_INVALID("SAL-1146", "绩效规则参数不合法（保底量、基础绩效、超额单价须大于等于 0）"),
    /** 执行计价明细不存在或不属于当前基地可用范围 */
    PERF_RULE_DETAIL_INVALID("SAL-1147", "所选执行计价明细不存在或未挂载至当前基地"),
    /** 同基地×执行计价明细已存在规则 */
    PERF_RULE_DUPLICATE("SAL-1148", "该执行计价明细已配置绩效规则，请直接编辑原规则"),
    /** 绩效规则不存在或已删除 */
    PERF_RULE_NOT_FOUND("SAL-1149", "项目绩效规则不存在或已删除"),
    /** 尚无算薪快照可导出 */
    PERF_SNAPSHOT_NOT_FOUND("SAL-1150", "该考勤组当月尚未执行算薪，暂无绩效核对快照可导出");

    private final String code;
    private final String message;

    PayrollBasePerfErrorCode(String code, String message) {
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

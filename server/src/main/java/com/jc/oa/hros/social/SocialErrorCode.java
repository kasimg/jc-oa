package com.jc.oa.hros.social;

import com.jc.oa.common.web.ErrorCode;

/**
 * 社保公积金域错误码 (SOC-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 CON/SAL-1xxx 先例)。
 * 〔台账桩定位自研定案〕: 只落「列表 + 登记/编辑 + 停缴」最小闭环 —— 社保局/公积金中心缴费申报
 * 对接、基数年度调整联动、欠缴催缴动作全部不做; 状态 1 正常/2 欠缴为登记/编辑可翻的业务值,
 * 3 已停缴是 /stop 专属终态 (SOC-1007)。
 */
public enum SocialErrorCode implements ErrorCode {

    /** 记录不存在 (含逻辑删 / id 非数字) */
    RECORD_NOT_FOUND("SOC-1001", "缴纳记录不存在或已删除"),

    /** 员工×年月×险种 未删行内唯一 (编辑排除自身; DB partial unique 兜底) */
    RECORD_DUPLICATE("SOC-1002", "员工「{}」{}年{}月的{}记录已存在，同月同险种不可重复登记"),

    /** 险种码非 1 社保 / 2 公积金 */
    KIND_INVALID("SOC-1003", "险种 {} 不是合法码值（1 社保/2 公积金）"),

    /** 登记/编辑请求状态码非 1 正常 / 2 欠缴 (3 已停缴只经 /stop 落, 走本码拒从口入) */
    STATUS_INVALID("SOC-1004", "状态 {} 不是合法码值（1 正常/2 欠缴；已停缴请走停缴动作后不可再改）"),

    /** 金额非法 (负数 / 超 NUMERIC(12,2) 列宽; DB CHECK 双钉) */
    AMOUNT_INVALID("SOC-1005", "金额 {} 不合法（须为非负金额且不超过 {}）"),

    /** 员工不存在 (含逻辑删; hros_employee 只读反查) */
    EMPLOYEE_NOT_FOUND("SOC-1006", "员工 {} 不存在或已删除"),

    /** 已停缴终态拒改 (编辑与重复停缴同走本码; 〔台账桩裁剪〕无「恢复缴纳」动作) */
    STOPPED_FROZEN("SOC-1007", "该记录已停缴，不可再改值或重复停缴"),

    /** 缴纳年月越界 (年 1970~2100 / 月 1~12; 请求契约闸之外的入口防御) */
    PERIOD_INVALID("SOC-1008", "缴纳年月 {} 超出合法范围（年 1970~2100，月 1~12）"),

    /** 写侧 id 必须为数字串 (读侧筛选才允许非法值折未筛选) */
    ID_INVALID("SOC-1009", "id {} 不是合法数字");

    private final String code;
    private final String message;

    SocialErrorCode(String code, String message) {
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

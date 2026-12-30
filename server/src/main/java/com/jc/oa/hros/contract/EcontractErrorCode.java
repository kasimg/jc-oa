package com.jc.oa.hros.contract;

import com.jc.oa.common.web.ErrorCode;

/**
 * 电子合同域错误码 (CON-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 ORG/PER/APR/ATT/REC/SAL-1xxx 先例)。
 * 〔台账桩定位自研定案〕: 只落「列表 + 登记/编辑 + 解除」最小闭环 —— 外部电子签署对接、到期提醒推送、
 * 与入转调离联动全部不做; 「即将到期/已到期」不设定时任务, 读时按到期日现算标注 (EcontractMapping)。
 */
public enum EcontractErrorCode implements ErrorCode {

    /** 合同不存在 (含逻辑删 / id 非数字) */
    CONTRACT_NOT_FOUND("CON-1001", "合同记录不存在或已删除"),

    /** 合同编号未删行内唯一 (编辑排除自身; DB partial unique 兜底) */
    CONTRACT_NO_DUPLICATE("CON-1002", "合同编号「{}」已存在"),

    /** 类型码非 1 劳动合同 / 2 保密协议 / 3 实习协议 */
    CONTRACT_TYPE_INVALID("CON-1003", "合同类型 {} 不是合法码值（1 劳动合同/2 保密协议/3 实习协议）"),

    /** 期限类型码非 1 固定期限 / 2 无固定期限 */
    TERM_TYPE_INVALID("CON-1004", "期限类型 {} 不是合法码值（1 固定期限/2 无固定期限）"),

    /** 员工不存在 (含逻辑删; hros_employee 只读反查) */
    EMPLOYEE_NOT_FOUND("CON-1005", "员工 {} 不存在或已删除"),

    /** 日期非 yyyy-MM-dd (宽容尾巴同招聘 applyDate 口径) */
    DATE_INVALID("CON-1006", "日期「{}」不是合法的 yyyy-MM-dd 日期"),

    /** 到期日早于起始日 (DB CHECK 双钉, 入口防御先拦) */
    DATE_RANGE_INVALID("CON-1007", "到期日 {} 早于起始日 {}"),

    /** 固定期限必填到期日 */
    FIXED_TERM_END_REQUIRED("CON-1008", "固定期限合同必须填写到期日"),

    /** 无固定期限不带到期日 */
    OPEN_TERM_END_FORBIDDEN("CON-1009", "无固定期限合同不需要到期日"),

    /** 写侧 id 必须为数字串 (读侧筛选才允许非法值折未筛选) */
    ID_INVALID("CON-1010", "id {} 不是合法数字"),

    /** 已解除终态拒改 (编辑/重复解除同走本码; 〔台账桩裁剪〕无「恢复履行」动作) */
    STATUS_FROZEN("CON-1011", "合同已解除，终态不可再修改或重复解除");

    private final String code;
    private final String message;

    EcontractErrorCode(String code, String message) {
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

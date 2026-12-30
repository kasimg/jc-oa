package com.jc.oa.hros.payroll;

import com.jc.oa.common.web.ErrorCode;

/**
 * 基地薪酬反封账、电子工资条与工资发放批错误码 (V467 ticket 09, SAL-1151~1157).
 */
public enum PayrollBaseBatchErrorCode implements ErrorCode {

    /** 反封账闸: 考勤组当月已有已确认发放的工资记录，彻底禁止反封账 */
    BASE_UNSEAL_PAID_BLOCKED("SAL-1151", "该考勤组当月已有已确认发放的工资记录，禁止反封账"),

    /** 反封账闸: 存在未确认发放的工资发放批，须先逻辑删除再反封账 */
    BASE_UNSEAL_PAY_BATCH_EXISTS("SAL-1152", "存在未发放的工资发放批「{}」，请先删除该批次后再反封账"),

    /** 建批闸: 至少选择一名已封账员工 */
    BASE_BATCH_EMPLOYEES_REQUIRED("SAL-1153", "请至少选择一名已封账员工"),

    /** 建批闸: 所选员工当月计薪单尚未封账锁定 */
    BASE_BATCH_EMPLOYEES_NOT_LOCKED("SAL-1154", "所选员工「{}」当月计薪单尚未封账锁定，不能加入批次"),

    /** 发放批防重闸: 同一员工同月已进入有效工资发放批 */
    BASE_PAY_BATCH_EMP_DUPLICATED("SAL-1155", "员工「{}」当月已进入有效工资发放批「{}」，不能重复发薪"),

    /** 电子工资条防重闸: 同一员工当前封账版本已生成电子工资条 */
    BASE_SLIP_BATCH_VERSION_DUPLICATED("SAL-1156", "员工「{}」当前封账版本（v{}）已生成电子工资条，无需重复生成"),

    /** 批次名称长度超限 */
    BASE_BATCH_NAME_TOO_LONG("SAL-1157", "批次名称不能超过 50 个字符");

    private final String code;
    private final String message;

    PayrollBaseBatchErrorCode(String code, String message) {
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

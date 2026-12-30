package com.jc.oa.hros.payroll.enums;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;

/**
 * 薪酬区 (保密区薪酬管理 V333 + 基地薪酬三层隔离 V463):
 * 0 管理区 (普通薪酬, base_id=null) / 1 保密区 (镇江保密区, base_id=null) / 2 基地薪酬 (base_id 非空)。
 */
public enum PayrollZoneEnum {
    NORMAL(PayrollConfidentialConstants.ZONE_NORMAL),
    CONFIDENTIAL(PayrollConfidentialConstants.ZONE_CONFIDENTIAL),
    BASE(PayrollConfidentialConstants.ZONE_BASE);

    private final int code;

    PayrollZoneEnum(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
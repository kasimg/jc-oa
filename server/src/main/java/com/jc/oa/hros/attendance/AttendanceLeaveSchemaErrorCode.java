package com.jc.oa.hros.attendance;

import com.jc.oa.common.web.ErrorCode;

/**
 * 考勤-假期方案员工分配错误码 (ATT-1121~1128, V348/V349):
 * 非年假方案起止日期/有效期模式/年度天数/员工选择/目标假种计余额/同年度到期日冲突/
 * 已到期方案结束日期锁定/结束日期不能早于今天。
 * (AttendanceErrorCode 存量已抵 300 行 Checkstyle 线, 新组单列一文件)
 */
public enum AttendanceLeaveSchemaErrorCode implements ErrorCode {

    /** 非年假方案起止日期必填闸 */
    SCHEMA_EXPIRY_RANGE_REQUIRED("ATT-1121", "起止日期模式须填写假期开始时间和结束时间"),

    /** 非年假方案有效期模式闸 (仅允许 3=起止日期) */
    SCHEMA_ASSIGN_MODE_INVALID("ATT-1122", "非年假方案的有效期模式须为起止日期"),

    /** 非年假方案年度天数闸 (年度范围/边界/步进/合计) */
    SCHEMA_YEAR_DAYS_INVALID("ATT-1123", "年度天数配置非法：年度须在起止日期范围内，单年 0~366 天且按 0.5 天步进，合计须大于 0"),

    /** 非年假方案员工选择闸 (至少一人/存在且新增在职; 已选离职员工保留放行) */
    SCHEMA_EMPLOYEE_INVALID("ATT-1124", "员工分配非法：{}"),

    /** 非年假方案目标假种未开启计余额闸 (提示先到休假设置开启) */
    SCHEMA_BALANCE_NOT_ENABLED("ATT-1125", "假种「{}」未开启计余额，请先到休假设置开启后再保存"),

    /** 同员工同假种同一年度叠加不同到期日方案冲突闸 (V349 Q5D) */
    SCHEMA_EXPIRY_CONFLICT("ATT-1126", "员工「{}」{} 年度「{}」已有到期日为 {} 的方案「{}」，同一员工同假种同年度到期日必须一致"),

    /** 已到期方案禁止修改结束日期 (续期须新建方案, V349 Q3A) */
    SCHEMA_EXPIRED_END_DATE_LOCKED("ATT-1127", "方案已到期，不能修改结束日期；如需续期请新建方案"),

    /** 非年假方案结束日期不能早于今天 (V349 Q4A) */
    SCHEMA_END_DATE_PAST("ATT-1128", "非年假方案的假期结束日期不能早于今天");

    private final String code;
    private final String message;

    AttendanceLeaveSchemaErrorCode(String code, String message) {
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
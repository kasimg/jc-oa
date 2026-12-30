package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 假期方案 (V146 hros_leave_schema; V348 非年假员工分配):
 * 年假方案 = 每假种一版年资档规则 (有效期模式 1自然年/2入职日顺延 + autoGrant + 年资档 JSONB);
 * 非年假方案 (有效期模式 3起止日期) = 起止日期 + 员工多选 + 按年度天数, 同假种允许多条,
 * 保存时同步写入员工假期余额与流水。
 */
@Getter
@Setter
@TableName(value = "hros_leave_schema", autoResultMap = true)
public class AttendanceLeaveSchemaEntity extends BaseEntity {

    /** 假种 (hros_leave_type.code; 年假未删行内唯一, 非年假可多条) */
    private Integer leaveType;

    /** 方案名 */
    private String name;

    /** 有效期模式 (1自然年/2入职日顺延/3起止日期) */
    private Integer expiryMode;

    /** 年资自动发放开关 (仅年假) */
    private Boolean autoGrant;

    /** 年资档 (JSON 数组 [{minYears, days}]) */
    @TableField(value = "seniority_tiers", typeHandler = JsonbTypeHandler.class)
    private String seniorityTiers;

    /** 假期开始日期 (仅非年假起止日期模式) */
    private LocalDate startDate;

    /** 假期结束日期 (仅非年假起止日期模式) */
    private LocalDate endDate;

    /** 分配员工 id JSON 数组 [Long...] (仅非年假方案) */
    @TableField(value = "employee_ids", typeHandler = JsonbTypeHandler.class)
    private String employeeIds;

    /** 按年度假期天数 JSON 数组 [{year, days}...] (仅非年假方案) */
    @TableField(value = "year_days", typeHandler = JsonbTypeHandler.class)
    private String yearDays;

    /** 优先级 (展示排序) */
    private Integer priority;

    /** 启用开关 */
    private Boolean enabled;

    /** 年假方案适用范围 (JSON 数组 {"deptIds":[],"userIds":[],"roleIds":[]}; 三维全空 = 全员适用) */
    @TableField(value = "assign", typeHandler = JsonbTypeHandler.class)
    private String assign;
}

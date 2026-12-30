package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 假期类型字典 (V146 hros_leave_type): 码位对齐原站 vacation_type_list;
 * has_balance 决定假种是否参与余额/流水/清零; unit 1天/2小时 (哺乳假小时制);
 * ext 规则参数 (V208) 供发起口资格校验消费。
 */
@Getter
@Setter
@TableName(value = "hros_leave_type", autoResultMap = true)
public class AttendanceLeaveTypeEntity extends BaseEntity {

    /** 假种码 (未删行内唯一) */
    private Integer code;

    /** 假种名 */
    private String name;

    /** 是否带薪 */
    private Boolean hasSalary;

    /** 是否额度假种 (有余额) */
    private Boolean hasBalance;

    /** 单位 (1天/2小时) */
    private Integer unit;

    /** 前端展示色 (可空) */
    private String color;

    /** 排序 */
    private Integer sortOrder;

    /** 发起请假默认选中 */
    private Boolean isDefault;

    /** 启用开关 */
    private Boolean enabled;

    /** 最小申请单位分钟 (V200: 下限兼步长, 0=不限, 默认 30; unit=天 额度种走半天档不受此校验) */
    private Integer minMinutes;

    /** 假种规则参数 JSON (V208: entitlement/attachLabel/attachMinDays/naturalDays/monthlyCapDays/maxDays) */
    @TableField(value = "ext", typeHandler = JsonbTypeHandler.class)
    private String ext;
}

package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 考勤组的薪资配置 (V291 合组刀; 原薪资组表退为配置载体, D1/D2/D4)。
 * 配置 = 发薪日/计薪周期月号区间/模板/自定义月计薪天数/转正调薪规则/计税方式, 挂在考勤组上;
 * 每个考勤组至多一份 (未删行内 att_group_id 唯一), 可以没有。成员真值单源 hros_att_group_member,
 * 组名/启用位取绑定考勤组 (V291 已删独立组名 name / 圈定部门 scope_department_ids / 启用 enabled)。
 * V283 老规则退役: 计算方式 (calc_mode) / 月计薪时长 (month_days_mode) / 计算口径 (calc_standard) 三列删除。
 */
@Getter
@Setter
@TableName(value = "hros_sal_group", autoResultMap = true)
public class PayrollGroupEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 绑定考勤组 (hros_att_group; 未删配置行内唯一, 已删行可为空) */
    private Long attGroupId;

    /** 发薪日 (1~31 月号) */
    private Integer payDay;

    /** 计薪周期起 (1~31 月号, 允许跨月口径不校验与止的大小) */
    private Integer periodStartDay;

    /** 计薪周期止 (1~31 月号) */
    private Integer periodEndDay;

    /** 适用模板 (hros_sal_template 逻辑外键, SAL-1022) */
    private Long templateId;

    /** 自定义月计薪天数 (计时工资的月计薪工时 = 本值 × 8; 默认 21.75) */
    private BigDecimal customDays;

    /** 转正调薪月规则 (1 按转正后 / 2 按转正前 / 3 前后分段) */
    private Integer formalAdjustMode;

    /** 计税方式 (V150 hros_sal_tax_rule.method 码; 刀4 个税消费) */
    private Integer taxMethod;
}

package com.jc.oa.hros.approval.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批条件路由 (V145 hros_approval_route) —— 企微条件分支的非画布形态:
 * 条件 (申请部门 ∩ 时长阈值 ∩ 假种) AND 组合 + 优先级匹配 + 默认分支兜底,
 * 命中即按 nodes 节点链物化审批/抄送行。
 * 节点形状: [{kind: approver|cc, mode: sequence|any|all,
 * source: members|dept_leader|applicant_choice, userIds:[sys_user id]}]。
 */
@Getter
@Setter
@TableName(value = "hros_approval_route", autoResultMap = true)
public class ApprovalRouteEntity extends BaseEntity {

    /** 审批类型 (对齐 hros_approval_form.form_type 值域) */
    private Integer formType;

    /** 规则名 (同型未删行内唯一, APR-1080) */
    private String name;

    /** 优先级 (1~999, 小者先匹配; 同型非默认规则内唯一) */
    private Integer priority;

    /** 条件: 申请部门 (hros_department id JSON 数组; 空 = 不限) */
    @TableField(value = "dept_ids", typeHandler = JsonbTypeHandler.class)
    private String deptIds;

    /** 条件: 时长算子 (ApprovalDurationOpEnum 1~6; 空 = 不限) */
    private Integer durationOp;

    /** 条件: 时长比较值 (小时; 介于 = 下界) */
    private BigDecimal durationHours;

    /** 条件: 介于上界 (仅 op=介于 消费) */
    private BigDecimal durationHours2;

    /** 条件: 假种 (请假单 leave_type JSON 数组; 空 = 不限) */
    @TableField(value = "leave_types", typeHandler = JsonbTypeHandler.class)
    private String leaveTypes;

    /** 条件: 金额算子 (复用 ApprovalDurationOpEnum 码值 1~6 语义; 空 = 不限) */
    private Integer amountOp;

    /** 条件: 金额比较值 (介于 = 下界) */
    private BigDecimal amount;

    /** 条件: 介于上界 (仅 op=介于 消费) */
    private BigDecimal amount2;

    /** 审批人去重 (ApprovalDedupModeEnum 1 全部保留/2 自动通过重复/3 自动跳过重复; 默认 1) */
    private Integer dedupMode;

    /** 节点无人兜底 (ApprovalEmptyNodeModeEnum 1 拒绝发起/2 跳过空节点; 默认 1) */
    private Integer emptyNodeMode;

    /** 节点链 (JSON 数组, 形状见类注释; 非数组/空链拒收 APR-1084) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String nodes;

    /** 默认分支 (未命中任何条件规则时走; 每型至多一条) */
    private Boolean isDefault;

    /** 启用开关 */
    private Boolean enabled;
}

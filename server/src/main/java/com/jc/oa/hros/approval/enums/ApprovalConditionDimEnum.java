package com.jc.oa.hros.approval.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * 流程树条件维度 (V163, F2 终表单源): dept=发起人部门 (hros_department id 集合; 判定=申请人
 * 部门祖先链 ∩ 值集非空, 刀① 显示名由「申请部门」改为「发起人部门」) /
 * duration=时长小时 (六算子, 同 route duration_op 码) / durationDays=时长天 (起止日历跨度,
 * 配给刀③: 天数阈值跨班次不失真, 政策分支 [1,3] 天用) / leaveType=假种 (码集合) /
 * amount=金额 (六算子) / empTag=员工标签 (刀2: hros_employee_label id 集合, 申请人标签
 * 集 ∩ 值集非空即命中; 「申请人 ∈ 指定几个人」原站口径用标签折算, 不另加成员维) /
 * initiator=发起人 (刀2 发起范围重构: 三型载荷 initiatorKind, 全类型恒可用 —— 第一层
 * 分支配此维只做路由分流 (发起全员), 见 ApprovalFlowResolveService)。
 * availableDims = 内置型组件自带维 (保存口拦截): 部门/员工标签/发起人全类型;
 * 时长=考勤五型(9/10/11/12/32); 假种=仅请假; 金额=薪酬三型(100/101/103)。
 * 自定义审批类型 (2000+) 走 customDims 按行推导 (部门/员工标签/发起人恒有); 时长维自定义行
 * 不做 (无起止时长计算, L2 计算绑定刀后置)。
 */
public enum ApprovalConditionDimEnum implements ApprovalKeyedEnum {

    DEPT("dept", "发起人部门"),
    DURATION("duration", "时长(小时)"),
    DURATION_DAYS("durationDays", "时长(天)"),
    LEAVE_TYPE("leaveType", "假种"),
    AMOUNT("amount", "金额"),
    EMP_TAG("empTag", "员工标签"),
    INITIATOR("initiator", "发起人");

    private final String key;
    private final String text;

    ApprovalConditionDimEnum(String key, String text) {
        this.key = key;
        this.text = text;
    }

    @Override
    public String key() {
        return key;
    }

    public String text() {
        return text;
    }

    /** 键值解析 (越界 null, 调用方闸) */
    public static ApprovalConditionDimEnum ofKey(String key) {
        return ApprovalKeyedEnum.ofKey(ApprovalConditionDimEnum.class, key);
    }

    /** 类型→可用维度元数据 (F2 终表; 值域对齐 ApprovalTypeEnum, 本域按码值不 import):
     *  内置型按组件自带维; 自定义型 (2000+) 走 {@link #customDims} 按行上控件/组件推导
     *  (FlowDefWriteService.presetOf 消费), 此处不再给自定义口径 */
    public static Set<ApprovalConditionDimEnum> availableDims(int formType) {
        return switch (formType) {
            case 9 -> EnumSet.of(DEPT, EMP_TAG, INITIATOR, DURATION, DURATION_DAYS, LEAVE_TYPE);
            case 10, 11, 12, 32 -> EnumSet.of(DEPT, EMP_TAG, INITIATOR, DURATION, DURATION_DAYS);
            case 100, 101, 103 -> EnumSet.of(DEPT, EMP_TAG, INITIATOR, AMOUNT);
            default -> EnumSet.of(DEPT, EMP_TAG, INITIATOR);
        };
    }

    /** 自定义型预设维 (V172 按金额控件, 条件维刀补假期类型, 刀2 补员工标签/发起人恒有):
     *  部门/员工标签/发起人恒有; 金额挂「金额供给」开关 (ext.controls 含 amount **或明细含
     *  金额列** —— 2026-11-13 金额维度贯通: 明细合计回填 form.amount, 两者运行时等价);
     *  假种挂假期类型供给 = 绑 LEAVE 组件或控件池挂 leaveType (resign 组件的同名 leaveType
     *  键是「离职类型」, 不算假种供给 —— 判定在调用方折好)。 */
    public static Set<ApprovalConditionDimEnum> customDims(boolean amountProvided,
            boolean leaveSupplied) {
        Set<ApprovalConditionDimEnum> dims = EnumSet.of(DEPT, EMP_TAG, INITIATOR);
        if (amountProvided) {
            dims.add(AMOUNT);
        }
        if (leaveSupplied) {
            dims.add(LEAVE_TYPE);
        }
        return dims;
    }
}

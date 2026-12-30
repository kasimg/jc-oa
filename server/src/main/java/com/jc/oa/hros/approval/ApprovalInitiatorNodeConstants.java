package com.jc.oa.hros.approval;

/**
 * 发起人节点常量 (审批流设计器刀3; 同域第二 Constants 先例见 ApprovalCtrlConstants ——
 * ApprovalConstants 已触 300 行硬闸): 树首固定「发起申请」节点 {kind:"initiator",
 * initiatorKind:1|2|3, values:[id...]}, values 空 = 全部可发起。三型判定复用
 * ApprovalInitiatorKindEnum + ApprovalFlowResolveService.initiatorHit; 与 initiator
 * **条件维** (只做路由分流) 正交, 本节点永不物化进 hros_approval_step。
 */
public final class ApprovalInitiatorNodeConstants {

    /** 树首节点 kind 值 (非叶非分支: 不物化, 求值直跳过) */
    public static final String KIND_INITIATOR = "initiator";
    /** 三型载荷键 (1 部门含下级 / 2 标签 / 3 指定成员) */
    public static final String NODE_KEY_INITIATOR_KIND = "initiatorKind";
    /** 值集键 (字符串 id 数组; 缺键/空数组 = 全部) */
    public static final String NODE_KEY_VALUES = "values";

    // ==== 结构闸与准入文案 (String.format/错误码单源, 禁散写) ====
    public static final String TEXT_INITIATOR_KIND_INVALID = "发起申请节点类型码值非法";
    public static final String TEXT_INITIATOR_VALUES_INVALID = "发起申请节点值集合须为字符串数组";
    public static final String TEXT_INITIATOR_DUPLICATED = "流程内至多一个发起申请节点";
    public static final String TEXT_INITIATOR_NOT_FIRST = "发起申请节点须位于流程首位";

    private ApprovalInitiatorNodeConstants() {
    }
}

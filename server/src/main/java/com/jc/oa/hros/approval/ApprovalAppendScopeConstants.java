package com.jc.oa.hros.approval;

/**
 * 自选追加范围常量 (本刀; 同域第二 Constants 先例见 ApprovalInitiatorNodeConstants /
 * ApprovalCtrlConstants —— ApprovalConstants 已触 300 行硬闸): allowAppend 节点的范围
 * 载荷键 (码表同 web INITIATOR_KINDS: 1 部门含下级 / 2 标签 / 3 指定成员) + 解析闸文案
 * + flowdef 读口下发两键 (展开后 sys_user id 数组, null = 不限)。
 * v4 切片 D 另收申请人自选范围 (choiceScope) 两键/两文案与 flowdef 读口两键 —— 同族载荷闸,
 * 但语义独立 (kind 含 0 不限, 不复用 appendScope 的 1/2/3 闸)。
 */
public final class ApprovalAppendScopeConstants {

    /** 范围类型键 (仅 allowAppend=true 且配了范围时写; 缺键/null = 不限) */
    public static final String NODE_KEY_APPEND_SCOPE_KIND = "appendScopeKind";
    /** 范围值集键 (id 域随型: 部门 id / 标签 id / sys_user id; 型值成对) */
    public static final String NODE_KEY_APPEND_SCOPE_VALUES = "appendScopeValues";

    // ==== 解析闸文案 (String.format/错误码单源, 禁散写) ====
    public static final String TEXT_APPEND_SCOPE_KIND_INVALID =
            "追加范围类型码值非法（须为 1 部门含下级 / 2 标签 / 3 指定成员）";
    public static final String TEXT_APPEND_SCOPE_VALUES_EMPTY = "追加范围选定类型后必须提供值集合";

    // ==== flowdef 读口 rows 两键 (Long id 数组; null = 不限;
    //      展开单源 = ApprovalAppendScopeQueryService, 与 apply 校验器同一份) ====
    public static final String FLOW_DEF_KEY_APPROVER_USER_IDS = "approverUserIds";
    public static final String FLOW_DEF_KEY_CC_USER_IDS = "ccUserIds";

    // ==== 申请人自选范围 (切片 D; 仅 source=applicant_choice 节点消费;
    //      码表 0 不限 / 1 部门含下级 / 2 标签 / 3 指定成员, 缺键/null = 不限) ====
    public static final String NODE_KEY_CHOICE_SCOPE_KIND = "choiceScopeKind";
    /** 范围值集键 (id 域随型: 部门 id / 标签 id / sys_user id; kind 1/2/3 有型必有值) */
    public static final String NODE_KEY_CHOICE_SCOPE_VALUES = "choiceScopeValues";

    // ==== 解析闸文案 (String.format/错误码单源, 禁散写) ====
    public static final String TEXT_CHOICE_SCOPE_KIND_INVALID =
            "自选范围类型码值非法（须为 0 不限 / 1 部门含下级 / 2 标签 / 3 指定成员）";
    public static final String TEXT_CHOICE_SCOPE_VALUES_EMPTY = "自选范围选定类型后必须提供值集合";

    // ==== flowdef 读口 rows 两键 (choiceUserIds = 带范围节点允许集交集展开后 id 数组,
    //      null = 不限 / 全 kind 0; needsChoice = 树内是否有 applicant_choice 叶) ====
    public static final String FLOW_DEF_KEY_CHOICE_USER_IDS = "choiceUserIds";
    public static final String FLOW_DEF_KEY_NEEDS_CHOICE = "needsChoice";

    private ApprovalAppendScopeConstants() {
    }
}

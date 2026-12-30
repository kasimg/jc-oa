package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算申请流转留痕 (V15 settle_apply_step, append-only; 前端 steps[])。
 * node 即 steps[].node ('PM 提交'/商务审批/供应商确认/总经办审批/财务审批/付款; 存量留痕行旧词「总经理审批」不回改);
 * action 值域 (V15 列注释): 0 存草稿 1 提交 2 通过 3 驳回 4 撤回 5 重提 6 财务驳回 ——
 * 读侧 ok = (action != 3) (付款节点复用 2 通过类, ok 语义无损);
 * steps[].role 无列 —— 由 node 现算 (SettleMapping.ROLE_BY_NODE, 节点↔角色是稳定映射)。
 */
@Getter
@Setter
@TableName("settle_apply_step")
public class SettleApplyStepEntity extends AppendOnlyEntity {

    /** 所属申请 (settle_apply.id) */
    private Long applyId;

    /** 申请版本 (写侧快照当时 ver; 读侧不输出) */
    private Integer version;

    /** 节点名 → 前端 steps[].node (照前端文案逐字) */
    private String node;

    /** 动作码 (值域见类注释) */
    private Integer action;

    /** 操作人显示名快照 → 前端 steps[].who (门户动作 = 供应商 main 联系人, 契约 A4 例外) */
    private String operatorName;

    /** 意见 → 前端 steps[].note */
    private String comment;
}

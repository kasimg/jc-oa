package com.jc.oa.hros.approval.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批流程定义树 (V163 hros_approval_flow_def) —— 企微同款嵌套画布的存储形态,
 * 每型一条 (form_type 未删行内唯一)。发起时才解析、改定义不影响在途, 无版本表;
 * 树形状见迁移文件头 (叶节点与 route 节点同形, 分支点含 branches+defaultNodes)。
 */
@Getter
@Setter
@TableName(value = "hros_approval_flow_def", autoResultMap = true)
public class ApprovalFlowDefEntity extends BaseEntity {

    /** 审批类型 (对齐 hros_approval_form.form_type 值域) */
    private Integer formType;

    /** 定义名 (画布页头展示) */
    private String name;

    /** 流程树 (JSONB, 结构闸单源 ApprovalFlowTreeParser; 非法保存口显式拒 APR-1093;
     *  发起全员, 树内 initiator 条件只做路由分流; 刀2 scope_kind/scope_values 列已 DROP) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String tree;

    /** 审批人去重 (ApprovalDedupModeEnum; 对齐 route 同名列, 默认 1 全部保留) */
    private Integer dedupMode;

    /** 节点无人兜底 (ApprovalEmptyNodeModeEnum 1 拒绝发起/2 跳过空节点; 默认 1) */
    private Integer emptyNodeMode;

    /** 启用开关 (停用 = 该型回退申请人自选链旧行为) */
    private Boolean enabled;

    /** 模板种类 (V172 引入; 刀2 变体体系退役: 列留库, 读写只认 1 默认流程) */
    private Integer defKind;

    /** 条件维度开关 (V172; 条件维刀退役: 停写不清, 列与存量值留库, 读口不消费) */
    @TableField(value = "cond_dims", typeHandler = JsonbTypeHandler.class)
    private String condDims;
}

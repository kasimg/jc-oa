package com.jc.oa.hros.approval.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批链节点 (V104 hros_approval_step)。
 * 一期只有「顺序单签」形态: seq 1..N 逐级, 会签/或签/转交/抄送全不做 (自研定案);
 * action null = 未处理, 2 同意 / 3 拒绝 (码对齐原站 timeline op_type), 动作即定节点终态不可改。
 */
@Getter
@Setter
@TableName("hros_approval_step")
public class ApprovalStepEntity extends BaseEntity {

    /** 所属单据 (hros_approval_form.id) */
    private Long formId;

    /** 链上顺序 1..10 */
    private Integer seq;

    /** 节点应处理人 (sys_user.id, 发起时显式指定; 流程设计器后置) */
    private Long approverUserId;

    /** 动作 (ApprovalActionEnum: null未处理/2同意/3拒绝) */
    private Integer action;

    /** 审批意见 (驳回必填, 同意可空) */
    private String comment;

    /** 处理时间 */
    private LocalDateTime actedAt;

    /** 节点多人审批方式 (V145: 1依次/2或签/3会签; 默认 1) */
    private Integer signMode;

    /** 节点种类 (V145: 1审批/2抄送留痕; 抄送行不参与动作, 推进时跨过并通知) */
    private Integer nodeKind;
}

package com.jc.oa.reim.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 报销流程留痕 (V18 reim_log, append-only)。
 * detail 即前端 logs[].what (文案与 mock 逐字); operator_name 即 who (NOT NULL, 写侧落会话昵称);
 * 读侧时间正序 (A8, ORDER BY id ASC)。
 * 注意: reim_log 无 updated_by/updated_at/deleted 列 (append-only 七列, V18 DDL)。
 *
 * <p>createdBy 此前<b>没建模</b> —— 列从 V18 起就在库里、由 OaMetaObjectHandler 从会话填，
 * 但实体没有这一格时 MyBatis-Plus 的 strictInsertFill 不触发，于是应用写的每一条留痕
 * created_by 恒 NULL，「谁点的按钮」当场丢掉 (/ 0924-2#4「所有节点展示实际审批人（审批账号）」
 * 要读的就是这一格)。继承 AppendOnlyEntity 把 id/createdBy/createdAt 三格一起收进基类口径
 * (与 settle_apply_step 同型)，零 migration —— 不加列、不加第二真相。</p>
 */
@Getter
@Setter
@TableName("reim_log")
public class ReimLogEntity extends AppendOnlyEntity {

    /** 报销单 id (reim_reimbursement.id) */
    private Long reimId;

    /** 动作: APPLY 发起 / FINANCE 财务审批 / GM 总经办审批 / REJECT 驳回 / REDO 重提 / PAY 支付 */
    private String action;

    /** 留痕文案 → 前端 logs[].what */
    private String detail;

    /** 操作人显示名快照 → 前端 logs[].who */
    private String operatorName;
}

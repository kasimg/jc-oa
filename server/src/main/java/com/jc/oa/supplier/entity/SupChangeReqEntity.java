package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商变更申请单 (V31 sup_change_req; 「供应商发起 → 商务确认」双通道)。
 * fields = 字段级 diff 快照 [{k,label,from,to}] JSONB 直出; payload = 提交全量快照
 * (确认后回写主档); state: 待商务确认/已生效/已驳回 (V31 列注释)。
 */
@Getter
@Setter
@TableName("sup_change_req")
public class SupChangeReqEntity extends BaseEntity {

    /** 申请编号 (契约 §2: SR + 8 位 base36, 唯一) */
    private String code;

    private Long supplierId;

    /** 待商务确认 / 已生效 / 已驳回 */
    private String state;

    /** 字段级 diff [{k,label,from,to}] (JSONB) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String fields;

    /** 变更全量快照 (JSONB; confirm 后回写主档) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String payload;

    /** 申请人留言 (可空) */
    private String note;

    /** 发起人显示名 (会话 nickname, A4) */
    private String initiatedBy;

    private LocalDateTime initiatedAt;

    /** 审批人显示名 (confirm/reject 时回填) */
    private String reviewedBy;

    /** 审批人账号 id (V61, 会话提取; 旧单 NULL=账号未知, 读侧反查 username 直出) */
    private Long reviewerId;

    private LocalDateTime reviewedAt;
}

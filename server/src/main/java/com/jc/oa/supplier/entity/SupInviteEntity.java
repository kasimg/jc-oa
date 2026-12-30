package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商邀约 token (V31 sup_invite, append-only 语义但作废走 UPDATE used_at ——
 * grep-guard 只禁 DELETE, UPDATE 允许)。created_by 列是 VARCHAR 显示名 (区别基类 Long),
 * 故不继承 AppendOnlyEntity, 独立声明; invite_by 映射列 created_by。
 * 语义: used_at NULL=有效; 非 NULL=已用/已作废 (重发=旧行全部置 used_at)。
 */
@Getter
@Setter
@TableName("sup_invite")
public class SupInviteEntity implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long supplierId;

    /** 一次性 token (uk 唯一; 32 位 hex) */
    private String token;

    /** 邀约人显示名 (列 created_by VARCHAR) */
    @TableField("created_by")
    private String inviteBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 失效时间 = created_at + 7 天 */
    private LocalDateTime expiresAt;

    /** NULL=有效; 非 NULL=已用/已作废 */
    private LocalDateTime usedAt;
}

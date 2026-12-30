package com.jc.oa.common.base;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * append-only 表基类 (工程细化 §1.3 例外项): 流水/快照/审计/消息/审批实例。
 * 无 updated_* / deleted — 永不 UPDATE/DELETE (CI grep 挡, 技术栈规范 §2.6-7)。
 */
@Getter
@Setter
public abstract class AppendOnlyEntity implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}

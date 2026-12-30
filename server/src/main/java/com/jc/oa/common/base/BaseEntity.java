package com.jc.oa.common.base;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.IdType;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 主数据/单据表基类 (工程细化 §1.3, 定案 Q5-A)。
 * 主键 = PG identity (BIGINT GENERATED ALWAYS AS IDENTITY), 应用侧 IdType.AUTO, 禁雪花。
 * 六字段: id / created_by / created_at / updated_by / updated_at / deleted (@TableLogic)。
 * 操作人从 Session 取 (OperatorHolder, P1 接线), 禁前端传 created_by。
 */
@Getter
@Setter
public abstract class BaseEntity implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删 (技术栈规范 §2.6-7): 主数据/单据禁物理 DELETE */
    @TableLogic
    private Boolean deleted = Boolean.FALSE;
}

package com.jc.oa.fin.entity;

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
 * 备注映射 (V18 exp_note_map): 流水备注左匹配 → 末级分类节点的建议行。
 * 消费方 = /exptree 页「备注映射」卡与映射自检 (读键 expMap, 写端点 /api/exp/map-save|map-remove)。
 *
 * <p>该表只有 audit 四列、<b>无 deleted</b> (V18 DDL) → 不继承 BaseEntity, 免逻辑删条件错拼
 * (同包 ExpNodeEntity 同款理由)。备注全量唯一由库侧 uk_exp_note 兜, 应用层先拦为好文案。</p>
 */
@Getter
@Setter
@TableName("exp_note_map")
public class ExpNoteMapEntity implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 流水备注前缀 (V18 VARCHAR(64) NOT NULL, uk_exp_note 唯一) */
    private String note;

    /** 映射到的 exp_node.id (前端消费的是它的 E 编码) */
    private Long nodeId;

    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}

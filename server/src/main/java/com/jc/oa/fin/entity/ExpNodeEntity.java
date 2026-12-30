package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 支出分类树 (V18 exp_node): 财务定档用途 E 编码与结算成本挂点同源。
 * fin 域自有实体 (2026-11-06 数据域清欠期②簇C 拍板): 管理端点/权限键/错误码/契约/同批兄弟表
 * 全在 fin, 树维护自起落在 <code>com.jc.oa.fin.service.ExpTreeWriteService</code>;
 * reim 域只 2 处 id↔code 只读投影, 走 <code>com.jc.oa.reim.mapper.ReimExpRefMapper</code> (禁写)。
 * 注意: exp_node 无 deleted 列 (V18 DDL) → 不继承 BaseEntity, 免逻辑删条件错拼;
 * audit 四列照映射, 否则改完名 updated_at 永远停在 V18 灌入时刻。
 */
@Getter
@Setter
@TableName("exp_node")
public class ExpNodeEntity {

    /** 主键 (identity) */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** E 编码 (E1 / E1-1 / E9, uk 唯一) → 前端 node */
    private String code;

    /** 父节点 id (NULL=第一层) */
    private Long parentId;

    /** 节点名 */
    private String name;

    /** 是否启用 */
    private Boolean enabled;

    /** 系统条目 (E9 其他) */
    private Boolean isSystem;

    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}

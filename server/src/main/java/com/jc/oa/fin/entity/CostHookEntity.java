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
 * 单据分类挂点 (V18 cost_hook): 一行 = 一枚挂点, 主键即 hook_key (settle 结算 / salary 工资)。
 * 读键 costHook 与写端点 /api/exp/hook-save 的对象; 无 deleted / 无 created_* (V18 DDL)。
 */
@Getter
@Setter
@TableName("cost_hook")
public class CostHookEntity implements Serializable {

    /** 挂点键 (ck_cost_hook_key 限 settle / salary) → 既是主键 */
    @TableId(value = "hook_key", type = IdType.INPUT)
    private String hookKey;

    /** 指向的 exp_node.id */
    private Long nodeId;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}

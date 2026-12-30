package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 工资表模板 (V118 hros_sal_template)。item_ids JSONB = 项目 id 字符串有序数组,
 * 即「月份工资表的列定义」快照 (原站语义 payroll.md §2.2; 第二刀建月度表时复制进表头)。
 * 项目存在性写侧闸 SAL-1013; 被薪资组挂载拒删 SAL-1014 (引用守卫链中段)。
 */
@Getter
@Setter
@TableName(value = "hros_sal_template", autoResultMap = true)
public class PayrollTemplateEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 模板名 (未删行内唯一) */
    private String name;

    /** 列定义: 工资项目 id 字符串有序数组 (JSON 字符串数组, 照考勤组 scope_* 手法) */
    @TableField(value = "item_ids", typeHandler = JsonbTypeHandler.class)
    private String itemIds;
}

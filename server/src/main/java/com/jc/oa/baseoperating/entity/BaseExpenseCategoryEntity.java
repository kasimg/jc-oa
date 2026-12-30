package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地支出分类字典实体（V469 base_expense_category；预设 8 项不含自营工资，已引用只停用不物理删除）。
 */
@Getter
@Setter
@TableName("base_expense_category")
public class BaseExpenseCategoryEntity extends BaseEntity {

    private String name;
    private Integer sortNum;
    private Boolean enabled;
    private Boolean preset;
}

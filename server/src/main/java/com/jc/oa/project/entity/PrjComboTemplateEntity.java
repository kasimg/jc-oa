package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 组合模板库 (V297 prj_combo_template): 全局维度定义 (引用若干因子池 code, 无值);
 * 一级明细行选一个模板, 模板 1: 组合行 N (组合行填具体因子值)。
 */
@Getter
@Setter
@TableName(value = "prj_combo_template", autoResultMap = true)
public class PrjComboTemplateEntity extends BaseEntity {

    /** 模板名 (在册唯一) */
    private String name;

    /** 引用因子池 code 数组 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String factorCodes;

    /** 排序 */
    private Integer sortNo;
}

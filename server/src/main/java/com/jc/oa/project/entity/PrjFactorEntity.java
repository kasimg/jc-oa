package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 因子池 (V297 prj_factor): 全局维度因子, code 唯一稳定标识不可改, label 文案可改,
 * dict_type = 值域字典 code (值域闸沿用 PRJ-0030 同源 dict 值集)。
 */
@Getter
@Setter
@TableName("prj_factor")
public class PrjFactorEntity extends BaseEntity {

    /** 因子稳定标识 (组合行 factor_vals 键; 后台分配, 唯一) */
    private String code;

    /** 因子文案 (可编辑) */
    private String label;

    /** 值域字典 (sys_dict_type.dict_type) */
    private String dictType;

    /** 语义备注 (可选) */
    private String semantic;

    /** 排序 */
    private Integer sortNo;

    /** 启用 (未引用可退役 = active=false) */
    private Boolean active;
}

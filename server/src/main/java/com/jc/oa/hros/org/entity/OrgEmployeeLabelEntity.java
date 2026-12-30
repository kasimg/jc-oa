package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工标签 (V129 hros_employee_label) —— 扁平单层字典, 无标签组层 (§7.6)。
 * employee_number 为统计列: 员工侧打标归人事链, 一期无绑定表可聚合, 恒 0。
 */
@Getter
@Setter
@TableName("hros_employee_label")
public class OrgEmployeeLabelEntity extends BaseEntity {

    /** 标签名称 (未删行内唯一, 原站重名拦 132222) */
    private String labelName;

    /** 禁用状态 (原站行字段; 本轮无可观测启停写口, 新建恒 false) */
    private Boolean disabled;

    /** 挂标签员工数统计列 (人事绑定表未接入, 一期恒 0) */
    private Integer employeeNumber;

    /** 全局排序 */
    private Integer sort;
}

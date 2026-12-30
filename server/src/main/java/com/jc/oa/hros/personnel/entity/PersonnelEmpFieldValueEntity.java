package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工自定义字段值 (V136 hros_emp_field_value; 原站写入被接受但回读口缺失, 沙箱补值表让写读闭环)。
 * 一员工 × 一字段一行 (未删行内唯一), field_value 恒文本存储, 多选出逗号分隔。
 */
@Getter
@Setter
@TableName("hros_emp_field_value")
public class PersonnelEmpFieldValueEntity extends BaseEntity {

    /** 员工 id */
    private Long employeeId;

    /** 字段键 */
    private String fieldKey;

    /** 字段值 (文本; 多选逗号分隔) */
    private String fieldValue;
}

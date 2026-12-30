package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 员工紧急联系人 (V142 hros_emp_emergency; 多行, relationship 码同 RelationshipEnum)。 */
@Getter
@Setter
@TableName("hros_emp_emergency")
public class PersonnelEmpEmergencyEntity extends BaseEntity {

    private Long employeeId;

    private String contactName;

    private Integer relationship;

    private String mobile;

    private String address;

    private Boolean isPrimary;

    private Integer sortNo;
}

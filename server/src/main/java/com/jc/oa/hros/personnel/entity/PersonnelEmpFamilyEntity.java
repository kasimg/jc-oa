package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 员工家庭成员 (V142 hros_emp_family; 多行, relationship 码同 RelationshipEnum)。 */
@Getter
@Setter
@TableName("hros_emp_family")
public class PersonnelEmpFamilyEntity extends BaseEntity {

    private Long employeeId;

    private String memberName;

    private Integer relationship;

    private String mobile;

    private String address;

    private String birthdayMonth;

    private String company;

    private String jobTitle;

    private Integer sortNo;
}

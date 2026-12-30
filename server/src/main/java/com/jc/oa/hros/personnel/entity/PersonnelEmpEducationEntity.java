package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** 员工教育经历 (V142 hros_emp_education; 多行, 学历码同 EducationEnum, 学位码同 DegreeEnum)。 */
@Getter
@Setter
@TableName("hros_emp_education")
public class PersonnelEmpEducationEntity extends BaseEntity {

    private Long employeeId;

    private String school;

    private Integer education;

    private LocalDate enrollmentDate;

    private LocalDate graduationDate;

    private String major;

    private Integer degree;

    private Integer sortNo;
}

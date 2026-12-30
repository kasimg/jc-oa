package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** 员工工作经历 (V142 hros_emp_work_exp; 多行, 前公司/部门/职位/起止/描述)。 */
@Getter
@Setter
@TableName("hros_emp_work_exp")
public class PersonnelEmpWorkExpEntity extends BaseEntity {

    private Long employeeId;

    private String companyName;

    private String departmentName;

    private String positionName;

    private LocalDate startDate;

    private LocalDate endDate;

    private String workDesc;

    private Integer sortNo;
}

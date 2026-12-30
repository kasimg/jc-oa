package com.jc.oa.hros.contract.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** 员工合同台账 (hros_emp_contract): 签订/续签/办结/解除/终止全生命周期。 */
@Getter
@Setter
@TableName("hros_emp_contract")
public class EmpContractEntity extends BaseEntity {

    private Long employeeId;
    private Long contractTypeId;
    private Integer contractTypeNumber;
    private String contractNo;
    private Long contractCompanyId;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer termYear;
    private Integer signNum;
    private Integer status;
    private LocalDate signDate;
    private LocalDate finalizeDate;
    private LocalDate endDateActual;
    private String endReason;
    private String remark;
}

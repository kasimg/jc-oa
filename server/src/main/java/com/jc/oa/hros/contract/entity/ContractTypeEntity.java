package com.jc.oa.hros.contract.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 合同类型字典 (hros_contract_type): 系统 9 档; work_types = 适用用工性质码逗号串。 */
@Getter
@Setter
@TableName("hros_contract_type")
public class ContractTypeEntity extends BaseEntity {

    private Integer typeNumber;
    private String title;
    private String workTypes;
    private Boolean isSystem;
    private Boolean isUsed;
    private Integer orderNo;
    private String remark;
}

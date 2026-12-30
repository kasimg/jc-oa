package com.jc.oa.hros.contract.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 合同签约主体 (hros_contract_company): 员工合同挂靠的法人公司。 */
@Getter
@Setter
@TableName("hros_contract_company")
public class ContractCompanyEntity extends BaseEntity {

    private String name;
    private String shortName;
    private String legalPerson;
    private Long provinceId;
    private String provinceName;
    private Long cityId;
    private String cityName;
    private Long townId;
    private String townName;
    private String address;
    private String contactName;
    private Long groupContractCompanyId;
    private Long groupId;
    private Boolean isManage;
    private Integer source;
}

package com.jc.oa.hros.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.contract.entity.ContractCompanyEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_contract_company mapper (单表 CRUD 走 BaseMapper; 沙箱为只读字典 + 种子一行)。 */
@Mapper
public interface ContractCompanyMapper extends BaseMapper<ContractCompanyEntity> {
}

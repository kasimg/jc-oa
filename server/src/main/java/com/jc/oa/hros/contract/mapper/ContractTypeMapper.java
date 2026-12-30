package com.jc.oa.hros.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_contract_type mapper (单表 CRUD 走 BaseMapper; 字典只读回面)。 */
@Mapper
public interface ContractTypeMapper extends BaseMapper<ContractTypeEntity> {
}

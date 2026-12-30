package com.jc.oa.hros.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_emp_contract mapper (单表条件查/CRUD 走 wrapper 链式, 红线 D19)。 */
@Mapper
public interface EmpContractMapper extends BaseMapper<EmpContractEntity> {
}

package com.jc.oa.hros.contract.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.contract.entity.EcontractEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_con_contract mapper —— 台账桩单表 wrapper 为主 (红线 19), 无聚合/@Select。 */
@Mapper
public interface EcontractMapper extends BaseMapper<EcontractEntity> {
}

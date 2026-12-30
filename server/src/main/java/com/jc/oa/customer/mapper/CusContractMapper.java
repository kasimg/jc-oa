package com.jc.oa.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.customer.entity.CusContractEntity;
import org.apache.ibatis.annotations.Mapper;

/** cus_contract mapper (单表查走 wrapper; 创建人昵称跨域反查 2026-11-07 迁 {@link CusUserRefMapper}) */
@Mapper
public interface CusContractMapper extends BaseMapper<CusContractEntity> {
}

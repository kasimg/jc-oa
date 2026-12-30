package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import org.apache.ibatis.annotations.Mapper;

/** SupBankAccount mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface SupBankAccountMapper extends BaseMapper<SupBankAccountEntity> {
}

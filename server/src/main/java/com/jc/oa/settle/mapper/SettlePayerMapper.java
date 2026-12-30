package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettlePayerEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * settle_payer mapper (单表查走 wrapper, 零 XML) —— 惰性登记打款公司行插入用。
 */
@Mapper
public interface SettlePayerMapper extends BaseMapper<SettlePayerEntity> {
}

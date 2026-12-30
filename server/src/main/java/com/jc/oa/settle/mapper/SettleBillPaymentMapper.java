package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * settle_bill_payment mapper (单表查走 wrapper, 零 XML) —— append-only 正序读。
 */
@Mapper
public interface SettleBillPaymentMapper extends BaseMapper<SettleBillPaymentEntity> {
}
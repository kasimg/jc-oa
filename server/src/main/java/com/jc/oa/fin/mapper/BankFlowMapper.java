package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.BankFlowEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * bank_flow mapper (单表查走 wrapper, 零 XML)。
 * 排序 (契约 §1: trade_date DESC, id DESC) 在 service 组装; 核销关系跨表走 FinRefMapper。
 */
@Mapper
public interface BankFlowMapper extends BaseMapper<BankFlowEntity> {
}

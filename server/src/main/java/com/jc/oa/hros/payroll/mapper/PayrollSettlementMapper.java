package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_settlement mapper —— 单表 wrapper 为主 (红线 D19)。 */
@Mapper
public interface PayrollSettlementMapper extends BaseMapper<PayrollSettlementEntity> {
}

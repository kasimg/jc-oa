package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_monthly mapper —— 单表 wrapper 为主 (红线 D19: 分页/批查/前月累计都是单表条件查)。 */
@Mapper
public interface PayrollMonthlyMapper extends BaseMapper<PayrollMonthlyEntity> {
}

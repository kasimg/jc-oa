package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEditLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_monthly_edit_log mapper —— 单表 wrapper 为主 (红线 D19); append-only 只插不查改删。 */
@Mapper
public interface PayrollMonthlyEditLogMapper extends BaseMapper<PayrollMonthlyEditLogEntity> {
}

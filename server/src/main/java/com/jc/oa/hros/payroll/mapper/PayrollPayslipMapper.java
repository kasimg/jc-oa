package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_payslip mapper —— 单表 wrapper 为主 (红线 D19)。 */
@Mapper
public interface PayrollPayslipMapper extends BaseMapper<PayrollPayslipEntity> {
}

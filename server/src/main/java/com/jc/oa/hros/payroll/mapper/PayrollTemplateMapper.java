package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_template mapper —— 单表 wrapper 为主; 「被项目引用」守卫走 JSONB 包含 apply (SAL-1004)。 */
@Mapper
public interface PayrollTemplateMapper extends BaseMapper<PayrollTemplateEntity> {
}

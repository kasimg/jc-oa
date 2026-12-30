package com.jc.oa.hros.payroll.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_sal_group mapper —— 单表 wrapper 为主; 模板引用守卫走 template_id 等值计数 (SAL-1014)。 */
@Mapper
public interface PayrollGroupMapper extends BaseMapper<PayrollGroupEntity> {
}

package com.jc.oa.hros.payroll.mapper;

import com.jc.oa.hros.payroll.PayrollConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_config 只读取值投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写)。V287 日报扣款只读「日报结算起算月」一枚键; 改值 = 管理员改库 (V287 迁移已种)。
 */
@Mapper
public interface PayrollSysConfigRefMapper {

    /** 按键取值 (缺行/空值返回 null, 调用方回落默认; 禁写, 只读) */
    @Select("""
            select config_value from sys_config
             where deleted = false and config_key = #{key}
             limit 1
            """)
    String valueByKey(@Param(PayrollConstants.PARAM_CONFIG_KEY) String key);
}
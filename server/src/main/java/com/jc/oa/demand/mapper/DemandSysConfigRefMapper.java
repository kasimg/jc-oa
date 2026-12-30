package com.jc.oa.demand.mapper;

import com.jc.oa.demand.DemandConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_config 只读反查投影 (红线 19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写)。需求域只读「默认受理人」一枚键; 写端点在 system 域
 * (SystemController.demandDefaultHandlerSave)。
 */
@Mapper
public interface DemandSysConfigRefMapper {

    /** 按键取值 (缺行/空值返回 null, 调用方按未配置处理) */
    @Select("""
            select config_value from sys_config
             where deleted = false and config_key = #{key}
             limit 1
            """)
    String valueByKey(@Param(DemandConstants.PARAM_CONFIG_KEY) String key);
}

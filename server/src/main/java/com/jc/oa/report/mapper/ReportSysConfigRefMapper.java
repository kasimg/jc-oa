package com.jc.oa.report.mapper;

import com.jc.oa.report.ReportConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_config 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写)。工作汇报只读「周期起点」一枚键; 写与配置端点不在本刀射程
 * (改值 = 管理员改库, V203 迁移注释已钉)。
 */
@Mapper
public interface ReportSysConfigRefMapper {

    /** 按键取值 (缺行/空值返回 null, 调用方回落默认) */
    @Select("""
            select config_value from sys_config
             where deleted = false and config_key = #{key}
             limit 1
            """)
    String valueByKey(@Param(ReportConstants.PARAM_KEY) String key);
}

package com.jc.oa.hros.attendance.mapper;

import com.jc.oa.hros.attendance.AttendancePatchCardConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_config 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写)。考勤域只读「补卡时限天数」「补卡仅限当月开关」两枚键 (V304);
 * 写端点在 system 域 (SystemController.patchCardDaysSave/patchCardCurrentMonthSave,
 * 照 checkinPhotoSave 先例)。
 */
@Mapper
public interface AttendanceSysConfigRefMapper {

    /** 按键取值 (缺行/空值返回 null, 调用方回落默认; 禁写, 只读) */
    @Select("""
            select config_value from sys_config
             where deleted = false and config_key = #{key}
             limit 1
            """)
    String valueByKey(@Param(AttendancePatchCardConstants.PARAM_CONFIG_KEY) String key);
}
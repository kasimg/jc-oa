package com.jc.oa.hros.checkin.mapper;

import com.jc.oa.hros.checkin.CheckinConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_config 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写)。打卡域只读「拍照开关」「活体开关」两枚键; 写端点在 system 域
 * (SystemController.checkinPhotoSave/checkinLivenessSave, 照 payTimingSave 先例)。
 */
@Mapper
public interface CheckinConfigRefMapper {

    /** 按键取值 (缺行/空值返回 null, 调用方回落默认 true) */
    @Select("""
            select config_value from sys_config
             where deleted = false and config_key = #{key}
             limit 1
            """)
    String valueByKey(@Param(CheckinConstants.PARAM_KEY) String key);
}
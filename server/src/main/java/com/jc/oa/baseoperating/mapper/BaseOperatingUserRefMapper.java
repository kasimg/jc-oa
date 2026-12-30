package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 只读投影（红线 19b 跨域只读走消费域 *RefMapper）。
 */
@Mapper
public interface BaseOperatingUserRefMapper {

    /** 账号投影行 */
    record UserRow(long id, String username, String nickname, Integer userType, Integer status) {
    }

    /** 按 id 查未删账号 */
    @Select("""
        select id, username, nickname, user_type, status
          from sys_user
         where id = #{userId} and deleted = false
        """)
    UserRow findById(@Param(BaseOperatingConstants.PARAM_USER_ID) long userId);
}

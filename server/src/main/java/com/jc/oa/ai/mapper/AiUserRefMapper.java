package com.jc.oa.ai.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 只读投影 (单表无聚合, 跨域读免登记): 认人时现查账号状态/类型/是否须改密。
 * 故意不带 deleted 过滤, 由 Validator 判 deleted —— 已删账号必须识别为不可认证。禁写。
 */
@Mapper
public interface AiUserRefMapper {

    /** sys_user 认人投影行 */
    record UserRef(Long id, String username, String nickname, Integer userType, Integer status,
            Boolean mustChangePassword, Boolean deleted) {
    }

    /** 按账号 id 取认人行; 查无返回 null */
    @Select("""
        select id, username, nickname, user_type, status, must_change_password, deleted
        from sys_user where id = #{id} limit 1
        """)
    UserRef userOf(Long id);
}

package com.jc.oa.kbfile.mapper;

import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 系统角色只读投影 (红线 19b: 消费域 *RefMapper 只读投影; 无聚合/无跨域写, 免基线登记)。
 * 消费: 分配选项读端点 (启用角色 + 用户直接角色映射) 与下载分配闸「会话人直接启用角色集」。
 * 只认启用角色 (status=0) 且未删; 角色继承不展开。
 */
@Mapper
public interface KbFileSysRefMapper {

    /** 启用角色投影 (含预置与自定义, 按排序号出) */
    record RoleRow(Long id, String name) {
    }

    /** 用户直接挂载的启用角色对 */
    record UserRoleRow(Long userId, Long roleId) {
    }

    @Select("""
            select id, name from sys_role where deleted = false and status = 0 order by order_num, id
            """)
    List<RoleRow> enabledRoles();

    @Select("""
            select ur.user_id as userId, ur.role_id as roleId
            from sys_user_role ur join sys_role r on r.id = ur.role_id
            where r.deleted = false and r.status = 0
            order by ur.user_id, ur.role_id
            """)
    List<UserRoleRow> enabledUserRoles();

    @Select("""
            select ur.role_id from sys_user_role ur join sys_role r on r.id = ur.role_id
            where ur.user_id = #{userId} and r.deleted = false and r.status = 0
            """)
    List<Long> enabledRoleIdsOfUser(@Param(KbFileConstants.PARAM_USER_ID) long userId);
}
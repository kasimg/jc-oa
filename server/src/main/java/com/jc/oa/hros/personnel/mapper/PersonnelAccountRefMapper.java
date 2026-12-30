package com.jc.oa.hros.personnel.mapper;

import com.jc.oa.hros.personnel.PersonnelDetailTexts;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

/**
 * sys_user 只读反查投影 (红线 D19b 跨域只读口径, 禁写; 登录账号绑定 2026-11-01 F8)。
 * 内部账号 = user_type 0 且未删; 候选 = 未被任何在册员工关联的内部账号
 * (关联列 hros_employee.sys_user_id 在本域, join 判定合法)。
 */
@Mapper
public interface PersonnelAccountRefMapper {

    /** 候选账号行 (id + 登录名 + 显示名; 登录名升序) */
    record AccountOptionRow(long id, String username, String nickname) {
    }

    /** 未被任何未删员工关联的内部账号 (绑定下拉数据源) */
    @Select("""
        select u.id, u.username, u.nickname
          from sys_user u
         where u.deleted = false
           and u.user_type = 0
           and u.status = 0
           and not exists (select 1 from hros_employee e
                            where e.sys_user_id = u.id and e.deleted = false)
         order by u.username
         limit #{limit}
        """)
    List<AccountOptionRow> unbindCandidates(@Param(PersonnelDetailTexts.PARAM_LIMIT) int limit);

    /** 可绑定账号 (未删 + 内部 user_type 0 + 启用 status 0) 的登录名; 不符 = null (绑定闸用) */
    @Select("""
        select username from sys_user
         where id = #{userId} and deleted = false and user_type = 0 and status = 0
        """)
    String bindableUsername(@Param(PersonnelDetailTexts.PARAM_USER_ID) Long userId);

    /** 账号显示名 by id (查无/已删 null; 详情回显用) */
    @Select("""
        select username from sys_user where id = #{userId} and deleted = false
        """)
    String findUsernameById(@Param(PersonnelDetailTexts.PARAM_USER_ID) Long userId);
}

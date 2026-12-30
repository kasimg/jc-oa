package com.jc.oa.hros.personnel.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写)。人事域只消费一处: 台账「操作者」列按单据 created_by 反查显示名。
 * 照 OrgUserRefMapper / ApprovalUserRefMapper 先例; 禁注入 system 域 mapper/entity。
 */
@Mapper
public interface PersonnelUserRefMapper {

    /** 用户投影行 (id + 显示名; nickname 空折用户名) */
    record UserRow(long userId, String nickname) {
    }

    /** 全部未删账号 (沙箱账号量级, 全量单查一次拼 Map; 禁写, 只读) */
    @Select("""
        select id as user_id, coalesce(nullif(trim(nickname), ''), username) as nickname
        from sys_user
        where deleted = false
        """)
    List<UserRow> activeUsers();
}

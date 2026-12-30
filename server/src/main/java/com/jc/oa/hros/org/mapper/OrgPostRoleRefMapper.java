package com.jc.oa.hros.org.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import java.util.List;

/**
 * 岗位→角色映射只读反查投影 (红线 D19b 跨域只读口径, 禁写; 刀2 联动 2026-11-01)。
 * sys_post_role/sys_role 归 system 域写 —— 本域只 join 读名做岗位列表「对应角色」回显;
 * 维护写动作走 {@code PostRoleLinkService} 门面 (hros→system 单向)。
 */
@Mapper
public interface OrgPostRoleRefMapper {

    /** 映射行 (岗位 id + 角色名; 仅未删映射 + 未删角色) */
    record PostRoleNameRow(long postId, String roleName) {
    }

    /** 全量映射名表 (岗位列表一次反查, 禁逐行 N+1) */
    @Select("""
        select m.post_id, r.name as role_name
          from sys_post_role m
          join sys_role r on r.id = m.role_id and r.deleted = false
         where m.deleted = false
        """)
    List<PostRoleNameRow> mappedRoleNames();
}

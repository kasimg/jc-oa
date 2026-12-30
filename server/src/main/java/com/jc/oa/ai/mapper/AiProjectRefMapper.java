package com.jc.oa.ai.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * AI 项目写链只读投影 (*RefMapper 纯投影免登记): 客户商务负责人逗号串与助理候选池显示名。
 * 写死过滤 —— 已删客户/停用账号不进池。禁写。
 */
@Mapper
public interface AiProjectRefMapper {

    /** 客户商务负责人库内逗号串原文; 客户不存在或已软删 → null */
    @Select("select biz_owners from cus_customer where id = #{id} and deleted = false limit 1")
    String customerOwners(Long id);

    /** 项目助理候选显示名 = role_key='pa' 的启用有名账号 (SQL 与 PrjPersonnelRefMapper 逐字同源) */
    @Select("""
        select u.nickname from sys_user u
         join sys_user_role ur on ur.user_id = u.id
         join sys_role r on r.id = ur.role_id
         where r.role_key = 'pa' and r.status = 0 and r.deleted = false
         and u.status = 0 and u.deleted = false and coalesce(u.nickname, '') <> ''
        """)
    List<String> assistantNames();
}

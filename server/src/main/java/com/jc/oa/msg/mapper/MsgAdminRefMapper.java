package com.jc.oa.msg.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 消息管理面跨域只读反查 (sys_user×sys_user_role×sys_role; 禁写)。
 * ① ADMIN 受众: 关系查询按纪律一条 SQL 放消费域, 绑定 admin 角色的启用账号, 加第二个管理员零代码;
 * ② 模板编辑留痕读: 本域 sys_msg_template_log 左联 sys_user 取操作人昵称 (2026-11-07 数据域清欠期②
 * 自 MsgTemplateLogMapper.logs 原样搬入, SQL 不变; 留痕表写侧仍在 MsgTemplateLogMapper)。
 */
@Mapper
public interface MsgAdminRefMapper {

    /** 留痕行 (操作人昵称现查 sys_user; 已删账号回 NULL → 前端兜「管理员」) */
    record LogRow(Long tid, String action, String oldTitle, String oldContent, String newTitle,
            String newContent, String who, LocalDateTime createdAt) {
    }

    /** 绑定 admin 角色的启用账号 id (去重); 角色停用行/已删账号不进结果 */
    @Select("""
        select distinct u.id from sys_user u
        join sys_user_role ur on ur.user_id = u.id
        join sys_role ro on ro.id = ur.role_id
        where ro.role_key = 'admin' and u.status = 0
        and u.deleted = false and ro.deleted = false
        order by u.id
        """)
    List<Long> activeAdminIds();

    /** 模板编辑留痕全量 (id 倒序; 消费方按模板分组) */
    @Select("""
        select l.template_id as tid, l.action, l.old_title, l.old_content, l.new_title,
        l.new_content, u.nickname as who, l.created_at
        from sys_msg_template_log l
        left join sys_user u on u.id = l.created_by
        order by l.id desc
        """)
    List<LogRow> logs();
}

package com.jc.oa.msg.mapper;

import com.jc.oa.msg.MsgConstants;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 模板编辑留痕 (V6 sys_msg_template_log, append-only: 只 insert + 读, 禁 update/delete)。
 * 表无 updated/deleted 列, 故不建 entity、不走 BaseEntity。
 * 读侧 (左联 sys_user 取操作人昵称) 2026-11-07 迁 {@link MsgAdminRefMapper#logs}, 本类只留写。
 */
@Mapper
public interface MsgTemplateLogMapper {

    @Insert("""
        insert into sys_msg_template_log
        (template_id, action, old_title, old_content, new_title, new_content, created_by, created_at)
        values (#{tid}, #{action}, #{oldTitle}, #{oldContent}, #{newTitle}, #{newContent},
        #{createdBy}, now())
        """)
    void insertLog(@Param(MsgConstants.PARAM_TID) Long tid,
            @Param(MsgConstants.PARAM_ACTION) String action,
            @Param("oldTitle") String oldTitle, @Param("oldContent") String oldContent,
            @Param("newTitle") String newTitle, @Param("newContent") String newContent,
            @Param("createdBy") Long createdBy);
}

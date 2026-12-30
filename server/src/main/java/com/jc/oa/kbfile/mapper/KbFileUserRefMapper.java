package com.jc.oa.kbfile.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * kbfile 域跨域只读投影 (红线 19b: 消费域 *RefMapper 单表投影; 照 CusUserRefMapper /
 * DemandUserRefMapper 先例, 钦定形态免跨域 SQL 登记): 目录创建人 / 文件上传人显示名,
 * 全登录用户可读 (不依赖 admin-only 的 /api/sysadmin/users)。空昵称回落 username,
 * 只出活账号 (deleted=false); 查无由调用方兜底。
 */
@Mapper
public interface KbFileUserRefMapper {

    /** 投影行: userId = sys_user.id, name = 显示名 */
    record NameRow(Long userId, String name) {
    }

    @Select("""
            select id as userId, coalesce(nullif(trim(nickname), ''), username) as name
            from sys_user where deleted = false
            """)
    List<NameRow> activeUserNames();
}
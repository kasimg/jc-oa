package com.jc.oa.hros.checkin.mapper;

import com.jc.oa.hros.checkin.CheckinConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 可疑打卡通知接收人跨域只读反查 (红线 D19b: 关系查询一条 SQL 放消费域, 禁写)。
 * ① hr 基线角色启用账号 (配置为空时的回落受众, 照 MsgAdminRefMapper.activeAdminIds 形状);
 * ② 配置名单过滤有效内部账号 (停用/已删/供应商不进收件集)。
 */
@Mapper
public interface CheckinOrgRefMapper {

    /** 绑定 hr 角色的启用账号 id (去重); 角色停用行/已删账号不进结果 */
    @Select("""
        select distinct u.id from sys_user u
        join sys_user_role ur on ur.user_id = u.id
        join sys_role ro on ro.id = ur.role_id
        where ro.role_key = 'hr' and u.status = 0
        and u.deleted = false and ro.deleted = false
        order by u.id
        """)
    List<Long> activeHrIds();

    /** 给定 id 集中的启用内部账号 (user_type 0 内部; 保 id 升序, 调用方按存在性过滤) */
    @Select("""
        <script>
        select id from sys_user
         where deleted = false and status = 0 and user_type = 0 and id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
         order by id
        </script>
        """)
    List<Long> activeInternalIds(@Param(CheckinConstants.PARAM_IDS) List<Long> ids);
}
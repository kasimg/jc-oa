package com.jc.oa.flow.mapper;

import com.jc.oa.flow.FlowConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * flow 历史页跨域只读反查 (sys_role / sys_user; 禁写)。消费 = FlowQueryService 历史实例组装:
 * 角色码 → 显示名活源 (sys_role 全表, 含停用与自定义角色, 软删行不进 —— 原 SysRoleMapper wrapper 的
 * {@code @TableLogic} 同口径)、发起人登录名 (by 键)、审批账号 id→登录名 (steps[].acct)。
 * 2026-11-07 数据域清欠期② 收编: 原 FlowQueryService 直注 system 域 SysRoleMapper; usernameOf /
 * accountIndex 自 FlowInstanceMapper / FlowRecordMapper 原样搬入 (SQL 不变)。
 */
@Mapper
public interface FlowUserRefMapper {

    /** 角色码 → 显示名投影行 */
    record RoleNameRef(String rkey, String rname) {
    }

    /** 账号投影行 */
    record AcctRef(Long uid, String u) {
    }

    /** 全部未删角色 (id 升序; 同码取首行由调用方归并) */
    @Select("select role_key as rkey, name as rname from sys_role where deleted = false order by id")
    List<RoleNameRef> roleNames();

    /** 发起人登录名 (by); 账号不存在返回 null → 读侧落 "" (原样搬家: 本条不带 deleted 过滤) */
    @Select("select username from sys_user where id = #{id}")
    String usernameOf(@Param(FlowConstants.ID) Long id);

    /** id→登录名 投影 (即「点这一格的那个会话」; 先例 SettleRefMapper.accountIndex / ReimUserRefMapper.accountIndex)。
     *  不判启用: 已停用的账号当年照样批过单, 把人和停用状态一起抹掉就不是留痕了 (只过滤 deleted)。 */
    @Select("select id as uid, username as u from sys_user where deleted = false")
    List<AcctRef> accountIndex();
}

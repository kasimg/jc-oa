package com.jc.oa.msg.mapper;

import com.jc.oa.msg.MsgConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 通知受众跨域只读反查 (sys_user; 禁写)。单表投影, 启用且未删账号才进结果。
 * 消费: 发起人显示名回查 (InitiatorAudienceSource) + 全员公告广播收件人 (MsgWriteService.publish,
 * 2026-11-07 数据域清欠期② 收编, 原直注 system 域 SysUserMapper)。
 */
@Mapper
public interface MsgUserRefMapper {

    /** 发起人 id 缺失时按显示名反查 (重名返回多行, 由调用方判歧义: 多行即不发) */
    @Select("""
        select id as uid from sys_user where nickname = #{name} and status = 0
        and deleted = false order by id
        """)
    List<Long> activeUserIdsByName(@Param(MsgConstants.PARAM_NAME) String name);

    /** 全员广播收件人: 全部启用账号 id (status=0 + 未软删; 与原 wrapper 逐字同口径 —— 原查询无排序, 此处同样不排) */
    @Select("select id from sys_user where status = 0 and deleted = false")
    List<Long> enabledUserIds();

    /** 手机推送收件人闸: 内部账号 id (user_type=0 且启用未删; 供应商门户账号不上 app, 同 V81 路由口径) */
    @Select("select id from sys_user where user_type = 0 and status = 0 and deleted = false")
    List<Long> internalUserIds();
}

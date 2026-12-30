package com.jc.oa.msg.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.entity.SysMessageStatusEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 消息接收侧状态 mapper —— 已读 upsert 单源 (单条/批量两原语)。
 * 服务层原「查-无则 insert-有则 updateById」并发下撞 uk_sys_message_status
 * (两请求都看不到行 → 双 insert); 收敛为 PG ON CONFLICT 单语句:
 * 唯一键仲裁 + `where read_at is null` 保证已读行不再改写 (幂等回 0)。
 * 基座列显式给值 (自定义 SQL 不走 MyBatis-Plus 自动填充): 读状态行是本人动作,
 * created_by/updated_by 同 userId; deleted 恒 false (本域无逻辑删入口)。
 */
@Mapper
public interface SysMessageStatusMapper extends BaseMapper<SysMessageStatusEntity> {

    /** 单条已读 upsert → affected rows (1 = 本次真正置读, 0 = 已读过/行被 where 挡下) */
    @Insert("""
        insert into sys_message_status
        (message_id, user_id, read_at, created_by, created_at, updated_by, updated_at, deleted)
        values (#{messageId}, #{userId}, #{readAt}, #{userId}, now(), #{userId}, now(), false)
        on conflict (message_id, user_id) do update
        set read_at = excluded.read_at, updated_at = now()
        where sys_message_status.read_at is null
        """)
    int insertOrUpdateRead(@Param(MsgConstants.PARAM_MESSAGE_ID) Long messageId,
            @Param(MsgConstants.PARAM_USER_ID) Long userId,
            @Param(MsgConstants.PARAM_READ_AT) LocalDateTime readAt);

    /** 批量已读 upsert (同一 readAt) → affected rows (只数本次真正置读的行) */
    @Insert("""
        <script>
        insert into sys_message_status
        (message_id, user_id, read_at, created_by, created_at, updated_by, updated_at, deleted)
        values
        <foreach collection='ids' item='id' separator=','>
        (#{id}, #{userId}, #{readAt}, #{userId}, now(), #{userId}, now(), false)
        </foreach>
        on conflict (message_id, user_id) do update
        set read_at = excluded.read_at, updated_at = now()
        where sys_message_status.read_at is null
        </script>
        """)
    int insertOrUpdateReadAll(@Param(MsgConstants.PARAM_IDS) List<Long> ids,
            @Param(MsgConstants.PARAM_USER_ID) Long userId,
            @Param(MsgConstants.PARAM_READ_AT) LocalDateTime readAt);
}

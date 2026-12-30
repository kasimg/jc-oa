package com.jc.oa.msg.entity;

import com.jc.oa.common.base.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 消息接收侧状态 (V6 sys_message_status) —— 已读/软删, 软删仅隐藏不物理删。
 * UNIQUE (message_id, user_id); publish 不预建行 (无行 = 未读, 契约 §5-B5),
 * read-all 才首次 upsert。
 */
@Getter
@Setter
@TableName("sys_message_status")
public class SysMessageStatusEntity extends BaseEntity {

    /** 消息 id (sys_message.id) */
    private Long messageId;

    /** 接收人 sys_user.id */
    private Long userId;

    /** 已读时间 (NULL = 未读) */
    private LocalDateTime readAt;

    /** 软删时间 (NULL = 未删; 本域无入口, 读侧过滤恒带 IS NULL 照 rewrite 语义) */
    private LocalDateTime hiddenAt;
}

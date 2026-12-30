package com.jc.oa.msg.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 站内消息 (V6 sys_message, append-only: 已发送正文永不回溯)。
 * receiver_id 每人一行 (公告=全员广播, 契约 message.md §2); category 0 普通 1 催类,
 * 本域只发公告 (0); sender_id NULL = 系统触发, 本域 publish 显式落发布人。
 * 表 = 三列标准形状 (id identity + created_by/at), 继承 AppendOnlyEntity (基类实体刀 2026-11-07
 * 收编, 原自持三字段删除; strictInsertFill 只填 null — publish 显式 set 的 createdBy 让位不覆盖);
 * 无 updated_by/updated_at/deleted 列, 不继承 BaseEntity 免审计/逻辑删字段错拼 (reim_log 同款)。
 * 已读状态不在本表 — sys_message_status 每人一行另表。
 */
@Getter
@Setter
@TableName("sys_message")
public class SysMessageEntity extends AppendOnlyEntity {

    /** 模板 key → 前端 messages[].type (公告 notice_broadcast) */
    private String msgType;

    /** 0 普通 1 催类 (BR-MSG-12 气泡范围; 本域恒 0) */
    private Integer category;

    /** 标题 → messages[].title (publish 必填, MSG-0001) */
    private String title;

    /** 正文 → messages[].body (可空 → 前端 '') */
    private String content;

    /** 点击跳转 → messages[].link (可空 → '') */
    private String jumpUrl;

    /** 收件人 sys_user.id (NOT NULL, 每人一行) */
    private Long receiverId;

    /** 发送人 sys_user.id (NULL = 系统; publish 落发布人; createdBy 基类字段 publish 显式 set 同值 — strictFill 只填 null) */
    private Long senderId;
}

package com.jc.oa.ai.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * AI 接入个人 API 密钥 (V329 ai_api_key): 只存摘要, 撤销置 revoked_at, 不物理删。
 */
@Getter
@Setter
@TableName("ai_api_key")
public class AiApiKeyEntity extends BaseEntity {

    /** 密钥所属账号 (sys_user.id) */
    private Long userId;

    /** 展示名称 */
    private String name;

    /** 明文全文 SHA-256 小写十六进制 */
    private String keyDigest;

    /** 有效期至 */
    private LocalDateTime expiresAt;

    /** 最近使用时间 */
    private LocalDateTime lastUsedAt;

    /** 撤销时间 (空 = 未撤销) */
    private LocalDateTime revokedAt;
}

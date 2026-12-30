package com.jc.oa.ai.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * AI 批量创建幂等键 (V331 ai_idempotency_key): (user_id, idem_key) 唯一, response_json 存响应快照。
 */
@Getter
@Setter
@TableName("ai_idempotency_key")
public class AiIdempotencyEntity extends BaseEntity {

    /** 密钥所属账号 (sys_user.id) */
    private Long userId;

    /** Idempotency-Key 请求头值 */
    private String idemKey;

    /** 请求体规范 JSON 的 SHA-256 十六进制 */
    private String requestHash;

    /** 首次响应原文快照 (空 = 处理中占位) */
    private String responseJson;
}

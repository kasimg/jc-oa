package com.jc.oa.ai.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * AI 专项审计行 (V331 ai_audit_log): 预览/批量/核验每次进入服务落一行, 只存脱敏参数与业务编号。
 */
@Getter
@Setter
@TableName("ai_audit_log")
public class AiAuditLogEntity extends BaseEntity {

    /** 真实账号 (sys_user.id) */
    private Long userId;

    /** 密钥行 id */
    private Long keyId;

    /** 来源标识 */
    private String source;

    /** 链路追踪号 */
    private String traceId;

    /** 操作名 */
    private String operation;

    /** 脱敏业务参数 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String params;

    /** 外层信封状态 */
    private String resultStatus;

    /** 外层信封码 */
    private String resultCode;

    /** 首条问题固定句或异常类名 */
    private String errorReason;

    /** 业务编号 JSONB 数组 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String bizCodes;
}

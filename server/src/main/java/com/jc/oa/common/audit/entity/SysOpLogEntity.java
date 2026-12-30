package com.jc.oa.common.audit.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 全站写端点审计一行 (V36 sys_op_log, append-only; 轮6 ②)。
 * HTTP 面单点留痕: 谁在哪个端点发了什么、成没成、多久; 与域留痕 *Logs (业务面) 划界见迁移头注。
 */
@Getter
@Setter
@TableName(value = "sys_op_log", autoResultMap = true)
public class SysOpLogEntity extends AppendOnlyEntity {

    /** 操作人用户 id (无会话 null; 兜底名见 userName) */
    private Long userId;

    /** 操作人显示名快照 (无会话兜底「系统」保 NOT NULL) */
    private String userName;

    private String method;

    /** 含 query 串 */
    private String uri;

    /** 请求体快照 (password 族掩码; 超限 truncated 占位) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String params;

    private Boolean ok;

    /** 失败码: BizException 的 ErrorCode; 未捕获走 WebConstants.LOG_UNHANDLED */
    private String errCode;

    private Integer costMs;

    /** MDC traceId (响应头/日志三方对账) */
    private String traceId;

    private String ip;
}

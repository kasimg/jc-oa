-- V36: 全局写操作审计 (轮6 ②; OpLogAspect 全站 HTTP 写面单点留痕)
--   sys_op_log   写端点审计 (append-only)
--   划界: 本表 = HTTP 写面 (谁在哪个端点发了什么); 域留痕 *Logs = 业务面 (单据内的时间线);
--   sysadmin 域 sys_oper_log = 手工业务操作面, 三者并存不互替 (收编另立)。

CREATE TABLE sys_op_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT,
    user_name  VARCHAR(50)  NOT NULL, -- 操作人显示名快照 (无会话兜底「系统」)
    method     VARCHAR(10)  NOT NULL,
    uri        VARCHAR(500) NOT NULL, -- 含 query 串
    params     JSONB,                 -- 请求体快照 (password 族已掩码; 超限 truncated 占位)
    ok         BOOLEAN      NOT NULL,
    err_code   VARCHAR(50),
    cost_ms    INTEGER      NOT NULL,
    trace_id   VARCHAR(32)  NOT NULL, -- MDC traceId, 与响应头/日志三方对账
    ip         VARCHAR(64)  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_op_log_created_at ON sys_op_log (created_at DESC);
CREATE INDEX idx_sys_op_log_user ON sys_op_log (user_id, created_at DESC);
COMMENT ON TABLE sys_op_log IS '全站写端点审计 (HTTP 面; OpLogAspect 单点落; append-only; 轮6 ②)';

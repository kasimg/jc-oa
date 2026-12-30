-- V400 · 结算申请批次号序列与唯一登记 + 批次号原子发号
--   BT-NNN 改由数据库序列发号 (并发批量发起不撞号/不合并无关批次);
--   批次登记表以主键约束保证不同批次的批次号绝不重复 (同批多行共用同一号, 不直接压 settle_apply.batch_code 唯一)。
CREATE SEQUENCE settle_apply_batch_seq START 1;

DO $$
DECLARE max_seq BIGINT;
BEGIN
  SELECT COALESCE(max(n), 0) INTO max_seq
    FROM (
      SELECT (regexp_match(batch_code, '^BT-([0-9]+)$'))[1]::bigint AS n
        FROM settle_apply
       WHERE batch_code ~ '^BT-[0-9]+$'
    ) t;
  PERFORM setval('settle_apply_batch_seq', max_seq + 1, false);
END $$;

CREATE TABLE settle_apply_batch (
    code       VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_settle_apply_batch_code PRIMARY KEY (code)
);
COMMENT ON TABLE settle_apply_batch IS '结算申请批次号登记 (V400; 主键唯一保障不同批次不撞号)';

-- V429 · 批次号登记表幂等回填存量历史批次号, 并推进序列避免新发号撞历史号
INSERT INTO settle_apply_batch (code)
SELECT DISTINCT btrim(batch_code)
  FROM settle_apply
 WHERE batch_code IS NOT NULL
   AND btrim(batch_code) <> ''
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE max_seq BIGINT;
DECLARE cur BIGINT;
BEGIN
  SELECT COALESCE(max((regexp_match(btrim(batch_code), '^BT-([0-9]+)$'))[1]::bigint), 0)
    INTO max_seq
    FROM settle_apply
   WHERE btrim(batch_code) ~ '^BT-[0-9]+$';
  SELECT CASE WHEN is_called THEN last_value ELSE last_value - 1 END
    INTO cur
    FROM settle_apply_batch_seq;
  PERFORM setval('settle_apply_batch_seq', GREATEST(max_seq, cur) + 1, false);
END $$;

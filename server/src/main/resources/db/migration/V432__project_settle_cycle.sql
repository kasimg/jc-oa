-- =====================================================================
-- V432__project_settle_cycle.sql — 项目级结算周期 (ticket 04)
--   * 周期读写与权限以项目为界, 存 settle_project_cycle (project_id 有效唯一);
--   * 既有项目继承原客户级 settle_customer_cycle 规则:
--       自然月 → monthly, 跨月 → custom (保留起止日), 周结 → manual (手动指定),
--       原未配置 → 不落行 (读取默认 monthly); 新项目不落行同样默认 monthly;
--   * 仅迁移周期规则, 不触碰 settle_customer 已存起止日期/LEGACY/待核实标志。
--   * 幂等可重放: 已有有效行不覆盖 (已调整周期的项目不被回填)。
-- =====================================================================

CREATE TABLE IF NOT EXISTS settle_project_cycle (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id   BIGINT      NOT NULL,
    cycle_type   VARCHAR(16) NOT NULL DEFAULT 'monthly',
    start_day    SMALLINT,
    end_day      SMALLINT,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted      BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_settle_project_cycle_type CHECK (cycle_type IN ('monthly', 'custom', 'manual')),
    CONSTRAINT ck_settle_project_cycle_days CHECK (
        cycle_type <> 'custom'
        OR (start_day BETWEEN 1 AND 31 AND end_day BETWEEN 1 AND 31))
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_settle_project_cycle_project ON settle_project_cycle (project_id)
    WHERE deleted = FALSE;
COMMENT ON TABLE settle_project_cycle IS '项目结算周期 (项目级; 自然月/跨月/手动指定)';
COMMENT ON COLUMN settle_project_cycle.project_id IS '项目 (prj_project.id)';
COMMENT ON COLUMN settle_project_cycle.cycle_type IS 'monthly 自然月 / custom 跨月区间 / manual 手动指定';
COMMENT ON COLUMN settle_project_cycle.start_day IS '自定义区间起始日 (1~31, 如 21)';
COMMENT ON COLUMN settle_project_cycle.end_day IS '自定义区间结束日 (1~31, 如 20 = 次月 20 日)';

INSERT INTO settle_project_cycle (project_id, cycle_type, start_day, end_day)
SELECT p.id,
       CASE c.cycle_type
           WHEN 'custom' THEN 'custom'
           WHEN 'monthly' THEN 'monthly'
           WHEN 'weekly' THEN 'manual'
           ELSE 'monthly'
       END,
       CASE WHEN c.cycle_type = 'custom' THEN c.start_day ELSE NULL END,
       CASE WHEN c.cycle_type = 'custom' THEN c.end_day ELSE NULL END
FROM prj_project p
LEFT JOIN settle_customer_cycle c
       ON c.customer_id = p.customer_id AND c.deleted = FALSE
WHERE p.deleted = FALSE
  AND NOT EXISTS (
      SELECT 1 FROM settle_project_cycle x
      WHERE x.project_id = p.id AND x.deleted = FALSE
  );

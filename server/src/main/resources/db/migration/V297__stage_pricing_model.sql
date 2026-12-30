-- =====================================================================
-- V297__stage_pricing_model.sql — 环节计价配置大改 · 三层结构 (切片 1 数据层)
--   依据 docs/任务计划-环节计价配置大改-2026-12-15.md (grilling Q1–Q30 共识)。
--   让号: 开工时 main 最大号 V295 → 本刀计划起 V296; 收工前 main 合入 wecom 刀占
--   V296__wecom_broadcast_point, 本迁移顺延让号为 V297 (内容未变, 撞号让号纪律)。
--
--   三层结构:
--     * prj_customer_stage  客户环节字典 (全局: name → 执行环节集合 stages[],
--                           stages 引用 acceptStage 字典值; 名可改)
--     * prj_pricing_line    一级明细 (执行环节行: project_id + stage + template_id + sort_no)
--     * prj_pricing         二级组合行 (supplier_id IS NULL: factor_vals / est_qty /
--                           base_done / done_manual / sort_no) +
--                           供应商 ap 挂载行 (supplier_id 非空: combination_row_id →
--                           组合行 id, 只带 ap_price / ranges / supplier_headcount)
--
--   配置面两张全局表:
--     * prj_factor          因子池 (code 唯一稳定标识 / label 可改 / dict_type 值域字典)
--     * prj_combo_template  组合模板库 (factor_codes 引用因子池 code)
--
--   项目主档: + customer_stage_id (客户环节单选) + ar_price (客户环节级单一承接价)
--   结算行:   + combination_row_id (结算行 ↔ 组合行一对一; 唯一键改行 id 不跨组合合并)
--
--   存量回填 (全量迁移):
--     ① 老 acceptance_stages 反查/自动建客户环节字典项 → 项目回填 customer_stage_id
--     ② 老客户行 stage → 一条一级明细 (默认模板 数据类型×单位)
--     ③ 老 type+unit → 因子值因子化 (factor_vals.data_type / .unit)
--     ④ 老 ar 上移项目 ar_price (多值取 MIN, 老列保留待人工逐项目核)
--     ⑤ 老 done 冻累计入 base_done (客户行 done_qty 与供应商行 base_done+Σ日报 取大)
--     ⑥ 老供应商行挂回项目组合行 (combination_row_id)
-- =====================================================================

-- ---------- 1. 客户环节字典 ----------
CREATE TABLE prj_customer_stage (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(200)  NOT NULL,
    stages     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    sort_no    INT           NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_prj_customer_stage_name ON prj_customer_stage (name) WHERE deleted = FALSE;
COMMENT ON TABLE prj_customer_stage IS '客户环节字典 (全局: 名称 → 执行环节集合 stages[], 引用 acceptStage 字典值)';
COMMENT ON COLUMN prj_customer_stage.stages IS '执行环节集合 (acceptStage 字典值有序数组, 选客户环节自动带出执行环节一级明细)';

-- ---------- 2. 因子池 ----------
CREATE TABLE prj_factor (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code       VARCHAR(64)   NOT NULL,
    label      VARCHAR(100)  NOT NULL,
    dict_type  VARCHAR(64)   NOT NULL,
    semantic   VARCHAR(100),
    sort_no    INT           NOT NULL DEFAULT 0,
    active     BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_prj_factor_code ON prj_factor (code) WHERE deleted = FALSE;
COMMENT ON TABLE prj_factor IS '因子池 (全局: code 唯一稳定标识不可改, label 文案可改, dict_type = 值域字典 code)';
COMMENT ON COLUMN prj_factor.code IS '因子稳定标识 (组合行 factor_vals 的键; 后台分配, 不必字面 factor1..n)';
COMMENT ON COLUMN prj_factor.dict_type IS '值域字典 (sys_dict_type.dict_type: dataType / unit 等)';

-- ---------- 3. 组合模板库 ----------
CREATE TABLE prj_combo_template (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(100)  NOT NULL,
    factor_codes JSONB         NOT NULL DEFAULT '[]'::jsonb,
    sort_no      INT           NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_prj_combo_template_name ON prj_combo_template (name) WHERE deleted = FALSE;
COMMENT ON TABLE prj_combo_template IS '组合模板库 (全局: 维度定义, 引用若干因子池 code, 无值; 模板 1: 组合行 N)';
COMMENT ON COLUMN prj_combo_template.factor_codes IS '引用的因子池 code 有序数组 (组合行 factor_vals 键集 ⊆ 本数组)';

-- ---------- 4. 一级明细 (执行环节行) ----------
CREATE TABLE prj_pricing_line (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id  BIGINT        NOT NULL,
    stage       VARCHAR(100)  NOT NULL,
    template_id BIGINT,
    sort_no     INT           NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_prj_pricing_line ON prj_pricing_line (project_id, stage) WHERE deleted = FALSE;
CREATE INDEX idx_prj_pricing_line ON prj_pricing_line (project_id, sort_no);
COMMENT ON TABLE prj_pricing_line IS '项目一级明细 (执行环节行: 环节 + 组合模板; 纯汇总头, 自有价/量在二级组合行)';

-- ---------- 5. 二级组合行 / 供应商 ap 挂载 (prj_pricing 演进) ----------
ALTER TABLE prj_pricing ADD COLUMN parent_line_id BIGINT;
ALTER TABLE prj_pricing ADD COLUMN factor_vals JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE prj_pricing ADD COLUMN done_manual NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE prj_pricing ADD COLUMN combination_row_id BIGINT;
CREATE INDEX idx_prj_pricing_parent ON prj_pricing (parent_line_id);
CREATE INDEX idx_prj_pricing_combo ON prj_pricing (combination_row_id);
COMMENT ON COLUMN prj_pricing.parent_line_id IS '二级组合行所属一级明细 (prj_pricing_line.id; 供应商挂载行为 NULL)';
COMMENT ON COLUMN prj_pricing.factor_vals IS '组合行因子取值 {factorCode: value} (归一排序后做同一级下的业务唯一键)';
COMMENT ON COLUMN prj_pricing.done_manual IS '手填完成量 (done = base_done + done_manual, 与日报解耦)';
COMMENT ON COLUMN prj_pricing.combination_row_id IS '供应商 ap 挂载行 → 项目组合行 id (prj_pricing.id, supplier_id IS NULL)';

-- ---------- 6. 项目主档: 客户环节 + 客户环节级承接价 ----------
ALTER TABLE prj_project ADD COLUMN customer_stage_id BIGINT;
ALTER TABLE prj_project ADD COLUMN ar_price NUMERIC(14,4);
ALTER TABLE prj_project ADD CONSTRAINT ck_prj_project_ar_price CHECK (ar_price IS NULL OR ar_price >= 0);
COMMENT ON COLUMN prj_project.customer_stage_id IS '客户环节 (prj_customer_stage.id, 单选; 执行环节明细 = 其 stages 合集展开)';
COMMENT ON COLUMN prj_project.ar_price IS '客户环节级承接价 AR (单一价无时段, 客户对账额 = ar × Σ组合 done)';

-- ---------- 7. 结算行: 行键改组合行 id ----------
ALTER TABLE settle_apply_line ADD COLUMN combination_row_id BIGINT;
DROP INDEX uk_settle_apply_line;
CREATE UNIQUE INDEX uk_settle_apply_line ON settle_apply_line (apply_id, combination_row_id)
    WHERE deleted = FALSE AND combination_row_id IS NOT NULL;
CREATE INDEX idx_settle_apply_line_combo ON settle_apply_line (combination_row_id);
COMMENT ON COLUMN settle_apply_line.combination_row_id IS '结算行 ↔ 二级组合行一对一 (prj_pricing.id); 已占量按行 id 扣, 不跨组合合并';

-- ---------- 8. 种子: 内置因子 + 默认模板 ----------
INSERT INTO prj_factor (code, label, dict_type, semantic, sort_no) VALUES
    ('data_type', '数据类型', 'dataType', '数据类型', 0),
    ('unit', '计价单位', 'unit', '计价单位', 1);

INSERT INTO prj_combo_template (name, factor_codes, sort_no)
VALUES ('数据类型×单位', '["data_type","unit"]'::jsonb, 0);

-- ---------- 9. 存量回填①: 客户环节字典自动建项 ----------
WITH proj AS (
    SELECT id,
           acceptance_stages AS stages,
           (SELECT string_agg(v, '+' ORDER BY ord)
              FROM jsonb_array_elements_text(acceptance_stages) WITH ORDINALITY AS e(v, ord)) AS nm
      FROM prj_project
     WHERE deleted = FALSE
       AND jsonb_typeof(acceptance_stages) = 'array'
       AND jsonb_array_length(acceptance_stages) > 0
), dedup AS (
    SELECT DISTINCT ON (nm) nm AS name, stages
      FROM proj
     ORDER BY nm, stages::text
)
INSERT INTO prj_customer_stage (name, stages, sort_no)
SELECT name, stages, (ROW_NUMBER() OVER (ORDER BY name) - 1)::int
  FROM dedup
ON CONFLICT DO NOTHING;

UPDATE prj_project p
   SET customer_stage_id = cs.id
  FROM prj_customer_stage cs
 WHERE p.deleted = FALSE
   AND p.customer_stage_id IS NULL
   AND jsonb_typeof(p.acceptance_stages) = 'array'
   AND jsonb_array_length(p.acceptance_stages) > 0
   AND cs.deleted = FALSE
   AND cs.stages = p.acceptance_stages;

-- ---------- 10. 存量回填②: 老客户行 stage → 一级明细 ----------
INSERT INTO prj_pricing_line (project_id, stage, template_id, sort_no)
SELECT t.project_id, t.stage,
       (SELECT id FROM prj_combo_template WHERE name = '数据类型×单位' AND deleted = FALSE LIMIT 1),
       (ROW_NUMBER() OVER (PARTITION BY t.project_id ORDER BY t.first_id) - 1)::int
  FROM (
      SELECT project_id, stage, MIN(id) AS first_id
        FROM prj_pricing
       WHERE deleted = FALSE AND supplier_id IS NULL
         AND stage IS NOT NULL AND btrim(stage) <> ''
       GROUP BY project_id, stage
  ) t;

UPDATE prj_pricing r
   SET parent_line_id = l.id
  FROM prj_pricing_line l
 WHERE r.deleted = FALSE AND r.supplier_id IS NULL
   AND l.deleted = FALSE AND l.project_id = r.project_id AND l.stage = r.stage;

-- ---------- 11. 存量回填③: type + unit 因子化 ----------
UPDATE prj_pricing
   SET factor_vals = jsonb_build_object('data_type', coalesce(data_type, ''), 'unit', coalesce(unit, ''))
 WHERE deleted = FALSE AND supplier_id IS NULL;

-- ---------- 12. 存量回填④: 老 ar 上移项目 (多值取 MIN; 老列保留待人工逐项目核) ----------
UPDATE prj_project p
   SET ar_price = sub.ar
  FROM (
      SELECT project_id, MIN(ar_price) AS ar
        FROM prj_pricing
       WHERE deleted = FALSE AND supplier_id IS NULL AND ar_price IS NOT NULL
       GROUP BY project_id
  ) sub
 WHERE p.id = sub.project_id AND p.deleted = FALSE AND p.ar_price IS NULL;

-- ---------- 13. 存量回填⑤: 老 done 冻累计入 base_done ----------
--   客户行 done_qty 与各供应商行 (base_done + Σ日报产量) 取大, 冻结为组合行基线;
--   迁移后 done = base_done + done_manual (done_manual 起始 0), 不再随日报累加。
UPDATE prj_pricing c
   SET base_done = GREATEST(
       coalesce(c.done_qty, 0),
       coalesce((
           SELECT MAX(s.base_done + coalesce(d.sum_qty, 0))
             FROM prj_pricing s
             LEFT JOIN LATERAL (
                 SELECT COALESCE(SUM((it ->> 'qty')::numeric), 0) AS sum_qty
                   FROM daily_report dr,
                        jsonb_array_elements(COALESCE(dr.qty -> 'items', '[]'::jsonb)) it
                  WHERE dr.project_id = s.project_id
                    AND dr.supplier_id = s.supplier_id
                    AND dr.deleted = FALSE
                    AND it ->> 'type' = s.data_type
             ) d ON TRUE
            WHERE s.deleted = FALSE AND s.supplier_id IS NOT NULL
              AND s.combination_row_id = c.id
       ), 0))
 WHERE c.deleted = FALSE AND c.supplier_id IS NULL;

-- ---------- 14. 存量回填⑥: 老供应商行挂回项目组合行 ----------
UPDATE prj_pricing s
   SET combination_row_id = c.id
  FROM prj_pricing c
 WHERE s.deleted = FALSE AND s.supplier_id IS NOT NULL
   AND c.deleted = FALSE AND c.supplier_id IS NULL
   AND c.project_id = s.project_id
   AND c.stage = s.stage
   AND coalesce(c.data_type, '') = coalesce(s.data_type, '')
   AND coalesce(c.unit, '') = coalesce(s.unit, '');

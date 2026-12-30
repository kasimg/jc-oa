-- =====================================================================
-- V346__pricing_split.sql — 项目双侧独立计价: 客户计价行 + 执行计价明细归属
--   依据 docs/adr/0002-project-pricing.md:
--     * prj_customer_pricing: 客户计价行 (客户环节下一条承接报价: 类型/单位/队列/备注/AR/预估/人数)
--     * prj_pricing_line.customer_pricing_id: 执行环节行改挂客户计价行 (原 project×stage 全局唯一拆开)
--     * prj_pricing.customer_pricing_id: 每条执行计价明细显式归属一条客户计价行 (供应商挂载行同带)
--     * settle_apply_line.customer_pricing_id / settle_customer_line.customer_pricing_id: 历史单据归属快照
--   存量回填: 原共享字段作为两侧初始值; 原组合行按 (客户环节, 类型, 单位, 队列, 备注) 归入客户计价行;
--   历史单据原金额/明细不动, 仅按既有引用回填可确定的归属, 不明确者保持 NULL。
-- =====================================================================

CREATE TABLE prj_customer_pricing (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id          BIGINT        NOT NULL,
    customer_stage_id   BIGINT,
    data_type           VARCHAR(100)  NOT NULL DEFAULT '',
    unit                VARCHAR(50)   NOT NULL DEFAULT '',
    queue               VARCHAR(100),
    remark              VARCHAR(500),
    ar_price            NUMERIC(14,4),
    est_qty             NUMERIC(18,2) NOT NULL DEFAULT 0,
    supplier_headcount  INT           NOT NULL DEFAULT 0,
    sort_no             INT           NOT NULL DEFAULT 0,
    created_by          BIGINT,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by          BIGINT,
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted             BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_prj_customer_pricing_project ON prj_customer_pricing (project_id, sort_no);
CREATE INDEX idx_prj_customer_pricing_stage ON prj_customer_pricing (customer_stage_id);
COMMENT ON TABLE prj_customer_pricing IS '客户计价行 (客户环节下一项承接报价; 执行计价明细归属主行)';
COMMENT ON COLUMN prj_customer_pricing.project_id IS '项目 (prj_project.id)';
COMMENT ON COLUMN prj_customer_pricing.customer_stage_id IS '客户环节 (prj_customer_stage.id)';
COMMENT ON COLUMN prj_customer_pricing.data_type IS '数据类型 (客户侧, 字典 dataType)';
COMMENT ON COLUMN prj_customer_pricing.unit IS '计价单位 (客户侧, 字典 unit)';
COMMENT ON COLUMN prj_customer_pricing.queue IS '队列 (客户侧)';
COMMENT ON COLUMN prj_customer_pricing.remark IS '计价备注 (客户侧)';
COMMENT ON COLUMN prj_customer_pricing.ar_price IS '承接单价 AR (客户侧)';
COMMENT ON COLUMN prj_customer_pricing.est_qty IS '客户预估量 (每客户计价行计一次)';
COMMENT ON COLUMN prj_customer_pricing.supplier_headcount IS '供应商人数 (每客户计价行计一次)';

ALTER TABLE prj_pricing_line ADD COLUMN customer_pricing_id BIGINT;
ALTER TABLE prj_pricing ADD COLUMN customer_pricing_id BIGINT;
ALTER TABLE settle_apply_line ADD COLUMN customer_pricing_id BIGINT;
ALTER TABLE settle_customer_line ADD COLUMN customer_pricing_id BIGINT;

COMMENT ON COLUMN prj_pricing_line.customer_pricing_id IS '所属客户计价行 (prj_customer_pricing.id; 新模型必填, 存量未明归属者 NULL)';
COMMENT ON COLUMN prj_pricing.customer_pricing_id IS '执行计价明细所属客户计价行 (prj_customer_pricing.id; 供应商挂载行同带)';
COMMENT ON COLUMN settle_apply_line.customer_pricing_id IS '执行计价明细归属快照 (提交时取自 prj_pricing.customer_pricing_id)';
COMMENT ON COLUMN settle_customer_line.customer_pricing_id IS '客户计价行归属快照 (prj_customer_pricing.id; 存量不明者 NULL)';

DROP INDEX IF EXISTS uk_prj_pricing_line;
CREATE UNIQUE INDEX uk_prj_pricing_line_cp ON prj_pricing_line (customer_pricing_id, stage)
    WHERE deleted = FALSE AND customer_pricing_id IS NOT NULL;
CREATE INDEX idx_prj_pricing_line_project ON prj_pricing_line (project_id, stage);
CREATE INDEX idx_prj_pricing_cp ON prj_pricing (customer_pricing_id);
CREATE INDEX idx_settle_apply_line_cp ON settle_apply_line (customer_pricing_id);
CREATE INDEX idx_settle_customer_line_cp ON settle_customer_line (customer_pricing_id);

-- 存量回填: 原 prj_pricing 自身组合行 → 客户计价行 + 执行环节行归属
DO $$
DECLARE
    p RECORD;
    r RECORD;
    cs RECORD;
    cp RECORD;
    v_cs BIGINT;
    v_cpid BIGINT;
    v_sort INT;
    v_stage TEXT;
    v_stage_list TEXT[];
    v_tpl BIGINT;
    v_line_id BIGINT;
BEGIN
    FOR p IN SELECT id, coalesce(customer_stage_ids, '[]'::jsonb) AS css, customer_stage_id
             FROM prj_project WHERE deleted = FALSE LOOP
        FOR r IN
            SELECT px.id, px.data_type, px.unit, px.queue, px.remark, px.ar_price, px.est_qty,
                   px.supplier_headcount, px.sort_no, px.parent_line_id,
                   coalesce(nullif(l.stage, ''), nullif(px.stage, ''), '') AS eff_stage
            FROM prj_pricing px
            LEFT JOIN prj_pricing_line l ON l.id = px.parent_line_id AND l.deleted = FALSE
            WHERE px.project_id = p.id AND px.supplier_id IS NULL AND px.deleted = FALSE
              AND px.customer_pricing_id IS NULL
            ORDER BY coalesce(l.sort_no, px.sort_no, 0), coalesce(l.id, px.id), px.id
        LOOP
            v_stage := r.eff_stage;
            v_cs := NULL;
            FOR cs IN
                SELECT s.id, s.stages
                FROM jsonb_array_elements_text(p.css) WITH ORDINALITY AS x(csid, ord)
                JOIN prj_customer_stage s ON s.id::text = x.csid AND s.deleted = FALSE
                ORDER BY x.ord
            LOOP
                IF v_cs IS NULL AND cs.stages ? v_stage THEN
                    v_cs := cs.id;
                END IF;
            END LOOP;
            IF v_cs IS NULL AND p.customer_stage_id IS NOT NULL THEN
                SELECT s.id INTO v_cs FROM prj_customer_stage s
                WHERE s.id = p.customer_stage_id AND s.deleted = FALSE;
            END IF;

            SELECT cpr.id INTO v_cpid FROM prj_customer_pricing cpr
            WHERE cpr.project_id = p.id AND cpr.deleted = FALSE
              AND coalesce(cpr.customer_stage_id, 0) = coalesce(v_cs, 0)
              AND cpr.data_type = coalesce(r.data_type, '')
              AND cpr.unit = coalesce(r.unit, '')
              AND coalesce(cpr.queue, '') = coalesce(r.queue, '')
              AND coalesce(cpr.remark, '') = coalesce(r.remark, '')
            ORDER BY cpr.id LIMIT 1;
            IF v_cpid IS NULL THEN
                SELECT coalesce(max(sort_no), -1) + 1 INTO v_sort
                FROM prj_customer_pricing WHERE project_id = p.id AND deleted = FALSE;
                INSERT INTO prj_customer_pricing (project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, est_qty, supplier_headcount, sort_no)
                VALUES (p.id, v_cs, coalesce(r.data_type, ''), coalesce(r.unit, ''),
                    r.queue, r.remark, r.ar_price, coalesce(r.est_qty, 0),
                    coalesce(r.supplier_headcount, 0), v_sort)
                RETURNING id INTO v_cpid;
            END IF;
            UPDATE prj_pricing SET customer_pricing_id = v_cpid WHERE id = r.id;
        END LOOP;
    END LOOP;

    -- 供应商挂载行同步归属
    UPDATE prj_pricing mt
    SET customer_pricing_id = px.customer_pricing_id
    FROM prj_pricing px
    WHERE mt.supplier_id IS NOT NULL AND mt.combination_row_id = px.id
      AND mt.customer_pricing_id IS NULL AND px.customer_pricing_id IS NOT NULL;

    -- 每个客户计价行按其客户环节展开执行环节行
    FOR cp IN SELECT cpr.id, cpr.project_id, cpr.customer_stage_id, cpr.sort_no
              FROM prj_customer_pricing cpr WHERE cpr.deleted = FALSE ORDER BY cpr.project_id, cpr.sort_no, cpr.id LOOP
        v_stage_list := ARRAY[]::TEXT[];
        IF cp.customer_stage_id IS NOT NULL THEN
            SELECT array_agg(value) INTO v_stage_list
            FROM jsonb_array_elements_text(
                coalesce((SELECT stages FROM prj_customer_stage WHERE id = cp.customer_stage_id), '[]'::jsonb)) AS value;
            v_stage_list := coalesce(v_stage_list, ARRAY[]::TEXT[]);
        END IF;
        FOR r IN
            SELECT DISTINCT coalesce(nullif(l.stage, ''), nullif(px.stage, ''), '') AS st,
                   min(coalesce(l.sort_no, px.sort_no, 0)) AS ord
            FROM prj_pricing px
            LEFT JOIN prj_pricing_line l ON l.id = px.parent_line_id AND l.deleted = FALSE
            WHERE px.customer_pricing_id = cp.id AND px.supplier_id IS NULL AND px.deleted = FALSE
            GROUP BY 1 ORDER BY 2, 1
        LOOP
            IF r.st <> '' AND NOT (r.st = ANY(v_stage_list)) THEN
                v_stage_list := array_append(v_stage_list, r.st);
            END IF;
        END LOOP;

        v_sort := 0;
        FOREACH v_stage IN ARRAY v_stage_list LOOP
            IF v_stage = '' THEN
                CONTINUE;
            END IF;
            v_tpl := NULL;
            SELECT l.template_id INTO v_tpl FROM prj_pricing_line l
            WHERE l.project_id = cp.project_id AND l.stage = v_stage AND l.deleted = FALSE
            ORDER BY (l.template_id IS NULL), l.id LIMIT 1;
            INSERT INTO prj_pricing_line (project_id, customer_pricing_id, stage, template_id, sort_no)
            VALUES (cp.project_id, cp.id, v_stage, v_tpl, v_sort)
            RETURNING id INTO v_line_id;
            v_sort := v_sort + 1;
            UPDATE prj_pricing px
            SET parent_line_id = v_line_id, stage = v_stage
            WHERE px.customer_pricing_id = cp.id AND px.supplier_id IS NULL AND px.deleted = FALSE
              AND coalesce(nullif((SELECT ol.stage FROM prj_pricing_line ol
                                   WHERE ol.id = px.parent_line_id AND ol.deleted = FALSE), ''),
                          nullif(px.stage, ''), '') = v_stage;
        END LOOP;
    END LOOP;

    -- 已迁出的旧共享一级行不再作为有效行 (仍有组合行挂着的保留)
    UPDATE prj_pricing_line l
    SET deleted = TRUE
    WHERE l.deleted = FALSE AND l.customer_pricing_id IS NULL
      AND NOT EXISTS (SELECT 1 FROM prj_pricing px WHERE px.parent_line_id = l.id AND px.deleted = FALSE);
END $$;

-- 存量单据归属快照回填 (仅可确定者)
UPDATE settle_apply_line al
SET customer_pricing_id = px.customer_pricing_id
FROM prj_pricing px
WHERE al.customer_pricing_id IS NULL AND al.combination_row_id = px.id
  AND px.customer_pricing_id IS NOT NULL;

UPDATE settle_customer_line scl
SET customer_pricing_id = m.cid
FROM (
    SELECT DISTINCT ON (s.id) s.id AS sid, cpr.id AS cid
    FROM settle_customer_line s
    JOIN settle_customer sc ON sc.id = s.customer_id AND sc.deleted = FALSE
    JOIN prj_customer_pricing cpr ON cpr.project_id = sc.project_id AND cpr.deleted = FALSE
     AND cpr.customer_stage_id::text = s.customer_stage_id
     AND cpr.data_type = coalesce(s.data_type, '')
     AND cpr.unit = coalesce(s.unit, '')
     AND coalesce(cpr.queue, '') = coalesce(s.queue, '')
     AND coalesce(cpr.remark, '') = coalesce(s.pricing_remark, '')
    WHERE s.deleted = FALSE AND s.customer_pricing_id IS NULL
    ORDER BY s.id, cpr.id
) m
WHERE scl.id = m.sid;

UPDATE settle_customer_line scl
SET customer_pricing_id = px.customer_pricing_id
FROM prj_pricing px
WHERE scl.customer_pricing_id IS NULL AND scl.combination_row_id = px.id
  AND px.customer_pricing_id IS NOT NULL;

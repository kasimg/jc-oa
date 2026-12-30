-- =====================================================================
-- V306__flat_pricing_form.sql — 计价配置回旧版平铺表单 (server 侧数据层)
--   依据 docs/任务计划-计价配置回旧版-2026-12-16.md §3.3:
--     ① 项目主档 customer_stage_ids JSONB 数组 (从老单选 customer_stage_id 回填单元素);
--     ② prj_pricing.queue VARCHAR(100) (行级队列手填);
--     ③ 客户侧组合行 ar_price 空值用项目 ar_price 回填 (老行值优先保留);
--     ④ 客户侧组合行 supplier_headcount=0 用供应商挂载行人数之和回填。
--   老列 customer_stage_id / ar_price 保留不删。
-- =====================================================================

ALTER TABLE prj_project ADD COLUMN customer_stage_ids JSONB NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN prj_project.customer_stage_ids IS '客户环节 id 有序数组 (块序; 平铺多选), 老单选回填单元素数组';

UPDATE prj_project
   SET customer_stage_ids = jsonb_build_array(customer_stage_id::text)
 WHERE customer_stage_id IS NOT NULL
   AND jsonb_array_length(customer_stage_ids) = 0;

ALTER TABLE prj_pricing ADD COLUMN queue VARCHAR(100);
COMMENT ON COLUMN prj_pricing.queue IS '计价行队列 (行级手填选填, ≤100 字; 同逻辑行各环节组合行同值)';

-- 客户侧组合行 AR 回填: 空值取项目 ar_price, 老组合行 ar_price 非空保留
UPDATE prj_pricing r
   SET ar_price = p.ar_price
  FROM prj_project p
 WHERE r.deleted = FALSE AND r.supplier_id IS NULL
   AND r.ar_price IS NULL
   AND p.id = r.project_id AND p.deleted = FALSE
   AND p.ar_price IS NOT NULL;

-- 客户侧组合行人数回填: supplier_headcount=0 取供应商挂载行人数之和
UPDATE prj_pricing c
   SET supplier_headcount = sub.total
  FROM (
      SELECT combination_row_id AS combo_id,
             SUM(COALESCE(supplier_headcount, 0))::int AS total
        FROM prj_pricing
       WHERE deleted = FALSE AND supplier_id IS NOT NULL
         AND combination_row_id IS NOT NULL
       GROUP BY combination_row_id
  ) sub
 WHERE c.deleted = FALSE AND c.supplier_id IS NULL
   AND c.id = sub.combo_id
   AND COALESCE(c.supplier_headcount, 0) = 0;

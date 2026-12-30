-- 显式豁免的高危 DDL: 必须带 -- ddl-ok: <理由>
-- ddl-ok: 退役临时草稿表，生产已确认 0 行
DROP TABLE IF EXISTS tmp_legacy_draft;

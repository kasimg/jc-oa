-- =====================================================================
-- V277__approval_import_batch.sql — 审批单导入批次标记 (企微审批导入试点 v1)
--   * import_batch: 非空 = 历史补录/批量导入单 (全链静默不发通知); 可按批整删
--   * 正常业务单据恒 NULL, 不参与任何静默判定
-- =====================================================================

alter table hros_approval_form add column import_batch varchar(64);
comment on column hros_approval_form.import_batch is
    '导入批次标记 (企微导入试点 = wecom-pilot-v1; NULL = 正常单据, 非空 = 导入单全链静默)';
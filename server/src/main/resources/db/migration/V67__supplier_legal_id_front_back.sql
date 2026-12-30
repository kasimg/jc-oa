-- =====================================================================
-- V61 · 丙1 法人身份证拆正/反 (2026-10-19 批丙)
-- sup_file.kind 值域 legalId → legalIdFront/legalIdBack: 上传区拆「正/反」两格,
-- 都随 change-submit 全量快照走 (rewriteFiles 仍整组删了重写)。
-- 向上口径: 存量单证行无法区分正反, 全部归正面 —— 与前端 mock seed、
-- 抽屉「存量回显只进正面格」同一份映射; 反面由供应商后续上传补齐。
-- ---------------------------------------------------------------------
-- 手动重放参考 (仅 dev 库 flyway 失步时):
--   delete from flyway_schema_history where version = '61';
--   然后重启 8083 让整文件重放 —— 本文件天然幂等 (WHERE kind='legalId' 幂次收敛)。
-- =====================================================================

UPDATE sup_file SET kind = 'legalIdFront' WHERE kind = 'legalId';

COMMENT ON COLUMN sup_file.kind IS '分组键: base/license/legalIdFront/legalIdBack/credit/tax/other (V61: legalId 拆正/反, 存量归正面)';

-- V59: 日报汇总单轨 (原号 V52, 让号避与资产看板线已应用的 53-58 撞 out-of-order) (2026-10-18 定案): 日报只能汇总填写, 按供应商单独填报停用
--   (「暂且」—— 三列形状不动, 回退 = 加回前端入口 + DTO sup + parseSup, 零 migration)。
--   daily_report 新行恒 supplier_id IS NULL; 供应商信息走 qty JSONB 的 remark 键 (自由文本, 不强制)。
-- 同日唯一键换 NULLS NOT DISTINCT 唯一索引 (PG16 原生, NULL=NULL 亦判重): 库层照拦「同天双汇总」;
--   照 V1/V32 惯例加 partial (WHERE NOT deleted) —— 覆盖语义「删旧插新」走 @TableLogic 软删,
--   非 partial 会让软删行占死键位, 同日重填即撞唯一索引。
ALTER TABLE daily_report ALTER COLUMN supplier_id DROP NOT NULL;
ALTER TABLE daily_report DROP CONSTRAINT uk_daily_report;
CREATE UNIQUE INDEX uk_daily_report ON daily_report (project_id, supplier_id, report_date)
    NULLS NOT DISTINCT WHERE NOT deleted;

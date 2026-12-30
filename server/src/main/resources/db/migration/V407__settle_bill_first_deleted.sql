-- V407 — 结算单首单唯一部分索引补充逻辑未删除过滤 (ticket 04):
-- 逻辑删除的首单不再占用「供应商×打款公司×付款月」唯一键, 与 deleted = FALSE 查询口径一致。
DROP INDEX IF EXISTS uk_settle_bill_first;
CREATE UNIQUE INDEX uk_settle_bill_first ON settle_bill (supplier_id, payer_id, pay_month)
    WHERE is_supplement = FALSE AND status <> 7 AND deleted = FALSE;
COMMENT ON INDEX uk_settle_bill_first IS '在用首张结算单唯一 (V407 补 deleted = FALSE; 已退回/逻辑删豁免); 补单发号判重兜底';

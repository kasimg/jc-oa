-- V431__pricing_item_disabled.sql — 计价项停用/恢复可用性标记 (ticket 02 / ADR-0013)
--   * prj_customer_pricing.disabled: 客户计价行停用; 其下执行计价明细对新结算统一不可用, 重挂载/历史保留
--   * prj_pricing.disabled: 执行计价明细自身停用; 父行停用后再恢复只还原此标记为 false 的明细
--   新结算候选按「父行未停用 AND 明细自身未停用」计算有效可用性; 默认 FALSE 兼容存量配置。
-- =====================================================================

ALTER TABLE prj_customer_pricing
    ADD COLUMN disabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE prj_pricing
    ADD COLUMN disabled BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN prj_customer_pricing.disabled IS '停用标记: 停用后本行及下属执行计价明细退出新结算候选, 历史与挂载保留';
COMMENT ON COLUMN prj_pricing.disabled IS '执行计价明细停用标记 (供应商挂载行不单独停用; 有效可用性还需父客户计价行未停用)';

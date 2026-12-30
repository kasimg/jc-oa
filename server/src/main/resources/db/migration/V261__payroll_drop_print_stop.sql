-- =====================================================================
-- V261__payroll_drop_print_stop.sql — 退役「停薪确认单」打印开关
--   * 停薪名单功能已整体删除 (V259 DROP hros_sal_stop + 三端点), 该打印开关
--     只剩空转: 没有停薪确认单可打。企业设置里另两闸 (print_offering/
--     print_adjust) 与其打印品都在, 原样保留。
--   * V150 建列语句不动 (历史迁移不改写), 本迁移 DROP 该列。
--   * 列自带 DEFAULT TRUE, DROP COLUMN 直接带走 default 与 not-null, 无需前置语句。
-- =====================================================================

ALTER TABLE hros_sal_company_settings DROP COLUMN print_stop;

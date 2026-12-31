-- 工单 08: 补齐三组高频缺失索引 (ADR 0024, 安全非破坏式 CREATE INDEX IF NOT EXISTS)
CREATE INDEX IF NOT EXISTS idx_settle_bill_apply_bill_id ON settle_bill_apply (bill_id);
CREATE INDEX IF NOT EXISTS idx_sys_user_role_role_id ON sys_user_role (role_id);
CREATE INDEX IF NOT EXISTS idx_sys_role_menu_menu_id ON sys_role_menu (menu_id);

-- V26: ① rd_workday 补 BaseEntity 审计列 (V25 漏列 — 实体继承 BaseEntity 需全套审计 + deleted)
--      ② 日报菜单修正: 300/301 升为页面 (type 1 带 path, 与 V23/V24 页面菜单同款), 302 归为 301 子按钮
ALTER TABLE rd_workday
    ADD COLUMN created_by BIGINT,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN updated_by BIGINT,
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN deleted   BOOLEAN    NOT NULL DEFAULT FALSE;

UPDATE sys_menu SET menu_type = 1, path = '/daily', component = 'daily/index'
    WHERE id = 300;
UPDATE sys_menu SET menu_type = 1, path = '/daily/non-dev', component = 'daily/non-dev'
    WHERE id = 301;
UPDATE sys_menu SET parent_id = 301 WHERE id = 302;

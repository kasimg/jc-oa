-- 留痕值是附件名顿号串等展示串，长度无上限（V9 的 500 曾致确认事务回滚，2026-11-30 生产实证）
ALTER TABLE sup_change_log ALTER COLUMN old_value TYPE text,
                            ALTER COLUMN new_value TYPE text;
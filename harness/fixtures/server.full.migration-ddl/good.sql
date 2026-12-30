-- 合法迁移: 建表、加带默认值的非空列、带 WHERE 更新
CREATE TABLE IF NOT EXISTS demo_audit_log (
    id BIGSERIAL PRIMARY KEY,
    note VARCHAR(200) NOT NULL DEFAULT ''
);

ALTER TABLE demo_audit_log ADD COLUMN status INT NOT NULL DEFAULT 0;
UPDATE demo_audit_log SET status = 1 WHERE status = 0;

-- 非加列语句里的 NOT NULL / DROP 子句不是破坏性列变更
ALTER TABLE demo_audit_log ADD CONSTRAINT ck_demo_period CHECK (
    (start_on IS NULL AND end_on IS NULL)
    OR (start_on IS NOT NULL AND end_on IS NOT NULL AND end_on >= start_on));
ALTER TABLE demo_audit_log ALTER COLUMN status DROP DEFAULT;

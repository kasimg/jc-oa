-- 公司资料树根目录密码 (2026-12-17 追加需求): 根目录可设可选密码 (BCrypt 哈希), 未解锁者文件/下载拦截
-- 仅根目录存哈希 (parent_id IS NULL); 子目录不存密码, 继承所属根目录的锁
ALTER TABLE kb_dir ADD COLUMN password_hash VARCHAR(100);
COMMENT ON COLUMN kb_dir.password_hash IS '根目录密码 BCrypt 哈希 (NULL = 未设密码; 仅根目录行可非空, 子目录继承所属根)';
-- 公司资料下载分配 (任务计划 2026-12-15): 行级 assign JSONB, NULL/双空 = 全员 (旧语义, 零回填)
-- 闸: FileController kbfile 分支 → KbFileAssignGate (common SPI FileBizReadGate); 列表元信息仍全员可见
ALTER TABLE kb_file ADD COLUMN assign JSONB;
COMMENT ON COLUMN kb_file.assign IS '下载分配 {"deptIds":[Long],"userIds":[Long]}; NULL/双空=全员; 部门含子树';
-- path 反查归属行 containment 走 GIN (work_report receivers V203 先例)
CREATE INDEX idx_kb_file_files ON kb_file USING gin (files jsonb_path_ops);
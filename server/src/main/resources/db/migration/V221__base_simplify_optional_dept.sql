-- =====================================================================
-- V221 基地建档简化 (2026-11-06): 挂接组织节点转可选 + 基地名称自有列
--   * base_info.name 自有列: 历史上基地名 = 挂接节点名 (join 取名), 撤强挂后
--     名称必须自有 —— 存量行回填节点名 (节点缺位回退编码), 列 NOT NULL
--   * dept_id 转可空: 未挂接基地对数据域用户可见 (无边界 = 无域限);
--     uk_base_info_dept 部分唯一索引 PG 语义天然放行多 NULL
--   * 挂接闸不删: 建档传 deptId 仍走边界类型 (BASE-1003) + 一对一 (BASE-1004);
--     编码留空 = 服务端生成 BASE-NNN (既有最大序 +1), 编码建档后稳定 (编辑不换码)
-- =====================================================================

ALTER TABLE base_info ADD COLUMN name VARCHAR(100);

UPDATE base_info b
   SET name = COALESCE((SELECT d.name FROM hros_department d
                         WHERE d.id = b.dept_id AND d.deleted = FALSE), b.code)
 WHERE b.name IS NULL;

ALTER TABLE base_info ALTER COLUMN name SET NOT NULL;
ALTER TABLE base_info ALTER COLUMN dept_id DROP NOT NULL;

COMMENT ON COLUMN base_info.name   IS '基地名称 (建档简化刀起自有列; 存量行回填自挂接节点名, 节点缺位回退编码)';
COMMENT ON COLUMN base_info.dept_id IS '组织树边界节点 (category 5/6/7; 可空 = 未挂接, 后续需要再挂)';

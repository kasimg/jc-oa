-- =====================================================================
-- V266__approval_custom_type_sort.sql — 流程模板列表手工排序
--   (刀3 设计器 UX, 2026-11-15 拍板):
--   * hros_approval_custom_type + sort int NULL: 「流程设计」列表行拖拽
--     重排的落库位 (刀3 前行序 = 四组件组词表序 → 内置段 → 自定义段三段
--     摊平, 拖拽打散三段序统一为一张全序表; 分类徽章保留只作展示)。
--   * 存量行不回填 (全 NULL): 读序 order by sort asc nulls last,
--     form_type asc —— 未拖过的库首屏 = form_type 升序, 首次拖拽由
--     排序端点全量 1..n 重排落库; 新建模板 sort 恒 NULL 排尾部。
--   幂等: 纯加列无数据改写; ADD COLUMN 随迁移一次性落库 (Flyway 版本表
--   防重放), 重跑零副作用。
-- =====================================================================

ALTER TABLE hros_approval_custom_type ADD COLUMN sort int NULL;

-- =====================================================================
-- V265__approval_initiator_scope.sql — 发起人条件替发起范围 + 变体体系退役
--   (刀2 发起范围重构, 2026-11-15 拍板):
--   * 存量两行 (库内实查 2026-11-15: 31 行 def_kind 全 1, 仅 2004/2121
--     scope_kind=2 部门 ["2"] —— 2004 为运行期手工配置行, 2121 为 V240 种子):
--     tree 前置转换 —— 分叉组节点包住原顶层链, 分支 = 发起人·部门含下级
--     (initiatorKind=1, values = 原 scope_values), 原 scope 语义 (DEPT 祖先链
--     相交 = 含下级) 与 initiatorHit DEPT 判定同源, 行为等价 (仅该部门子树可发起)。
--     defaultNodes = 原顶层链副本: 解析器闸「分支点必配默认分支」非空硬拦 (保存口
--     与运行时同闸), 空数组树会在 resolve 时 APR-1093; 准入已挡范围外人, 部门内
--     恒命中分支, 默认列不可达 —— 副本仅过闸, 不改变路由结果。
--   * scope_kind / scope_values 两列 DROP (发起权限自此由树内 initiator 条件承载);
--     def_kind 列保留不删 (读写只认 1)。
--   * 其余 29 行 tree 逐字节不动 (scope_kind=1 全员 = 树内无发起人条件, 语义已等价)。
--   幂等: form_type + scope_kind=2 精确圈行, 全员行不触; DROP COLUMN 随迁移一次性
--   落库 (Flyway 版本表防重放)。
-- =====================================================================

UPDATE hros_approval_flow_def
   SET tree = jsonb_build_array(jsonb_build_object(
         'kind', 'branch',
         'branches', jsonb_build_array(jsonb_build_object(
           'name', '发起人',
           'priority', 1,
           'conditions', jsonb_build_array(jsonb_build_object(
             'dim', 'initiator', 'initiatorKind', 1, 'values', scope_values)),
           'nodes', tree)),
         'defaultNodes', tree)),
       updated_at = now()
 WHERE form_type IN (2004, 2121)
   AND deleted = FALSE
   AND def_kind = 1
   AND scope_kind = 2;

ALTER TABLE hros_approval_flow_def DROP COLUMN scope_kind, DROP COLUMN scope_values;

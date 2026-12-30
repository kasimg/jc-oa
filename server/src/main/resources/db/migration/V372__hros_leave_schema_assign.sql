-- =====================================================================
-- V372__hros_leave_schema_assign.sql — 年假方案适用范围 (部门/角色/人员)
--   2026-12-24 拍板: 年假方案新增/编辑增加部门、角色、人员选择 (同规章制度分配);
--   仅「年假」方案 (leave_type=5) 生效, 其余假种保存时后端强制置空;
--   JSONB 三维 {"deptIds":[Long],"userIds":[Long],"roleIds":[Long]}, 部门含子树;
--   NULL/三维全空 = 全员适用 (既有年假方案零回填, 兼容旧语义)。
-- =====================================================================

ALTER TABLE hros_leave_schema ADD COLUMN assign JSONB;
COMMENT ON COLUMN hros_leave_schema.assign IS
    '适用范围 {"deptIds":[Long],"userIds":[Long],"roleIds":[Long]}; NULL/三维全空=全员; 仅年假方案生效; 部门含子树';
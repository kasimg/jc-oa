-- =====================================================================
-- V192__post_role_unpreset.sql — 刀2 补丁: 基线五档去预置, 25 矩阵角色全可联动
--
--   testenv 演练 (2026-11-01) 发现: 基线档 总经办(gm)/项目总监(pdirector)/
--   运营总监(odirector)/商务总监(bdirector)/项目经理(pm) 与业务矩阵角色重名
--   且 is_preset=true —— SYS-0119 预置红线把 5 岗位映射拦死 (初始映射 20/25,
--   页面手工配也被拒)。拍板: 矩阵 25 角色须全部可自动联动 → 按基线 role_key
--   精准去预置 (不按 name, 防未来同名自定义角色误伤)。
--
--   其余预置档 (admin/business 商务专员/employee 员工/finance 财务/hr 人事/
--   supplier 供应商) 不动 —— 与矩阵角色无同名, 红线继续保护。
--   去预置后果 = 角色管理页可改档位/父角色; 删除仍有「已挂账号禁删」兜底
--   (五档现全有账号在挂); 停用本就未拦 (toggle 无 preset 闸)。
--   伴随代码修复: SysadminRoleQuery.baseOf 回落语义改为「预置或 key 命中基线
--   目录者回落 role_key」—— 基线身份由 key 决定与预置解耦, 否则载体缺失环境
--   (集成测试库) 五档掉 employee 档, 字段 ACL/数据范围漂移 (实测计价行 ap 被掩)。
--   末段复跑 V191 初始映射 (幂等), 五岗位就此按名字对齐补上。
-- =====================================================================

UPDATE sys_role SET is_preset = FALSE
 WHERE deleted = FALSE AND is_preset = TRUE
   AND role_key IN ('gm', 'pdirector', 'odirector', 'bdirector', 'pm');

-- ---------- 复跑 V191 初始映射 (幂等): 五岗位补上 ----------
INSERT INTO sys_post_role (post_id, role_id)
SELECT p.id, r.id
  FROM hros_position p
  JOIN sys_role r ON r.name = p.name AND r.deleted = FALSE
                 AND r.is_preset = FALSE AND r.status = 0
 WHERE p.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_post_role x
                    WHERE x.post_id = p.id AND x.deleted = FALSE);

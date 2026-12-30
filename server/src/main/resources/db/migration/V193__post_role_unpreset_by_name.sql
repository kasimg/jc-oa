-- =====================================================================
-- V193__post_role_unpreset_by_name.sql — 刀2 补丁二段: 按名字去预置(生产 role_key 方言)
--
--   生产侦察 (2026-11-02): 生产 role_key 命名与 dev 不同 —— 项目总监=
--   project-director / 商务总监=business-director (dev 为 pdirector/bdirector),
--   V192 按 key 去预置在生产只摘到 总经办(gm) 与 PM(pm) 两档, 项目总监/
--   商务总监仍是预置 → 同名岗位映射被 SYS-0119 拦死。
--   本段按矩阵角色名精准去预置 (拍板口径「矩阵 25 角色全部可自动联动」的
--   名字口径; 对 dev/testenv 幂等 —— 五档已由 V192 去过, 无行可更)。
--   生产去预置后载体无虞: 18 角色全有显式载体 base (项目总监=pdirector/
--   商务总监=bdirector), baseOf 不走回落。
--   剩余预置档: admin/人事/供应商/员工/商务/财务 六档 (与 testenv 一致),
--   SYS-0119 红线继续保护。
--   末段复跑初始映射 (幂等): V191/V192 已映射的岗位跳过; 生产部署时角色尚缺
--   的岗位由部署后 sync 建齐角色再跑同一句回填 (任务计划步骤 11)。
-- =====================================================================

UPDATE sys_role SET is_preset = FALSE
 WHERE deleted = FALSE AND is_preset = TRUE
   AND name IN ('总经办', '项目总监', '运营总监', '商务总监', '项目经理');

-- ---------- 复跑初始映射 (幂等, V191/V192 同款) ----------
INSERT INTO sys_post_role (post_id, role_id)
SELECT p.id, r.id
  FROM hros_position p
  JOIN sys_role r ON r.name = p.name AND r.deleted = FALSE
                 AND r.is_preset = FALSE AND r.status = 0
 WHERE p.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_post_role x
                    WHERE x.post_id = p.id AND x.deleted = FALSE);

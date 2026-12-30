-- =====================================================================
-- V263__hros_checkin_unban_and_portal_punch_off.sql — 打卡解禁线 刀② 「App 打卡解禁 + 门户打卡关停」
--   依据 docs/任务计划-App打卡解禁上线-2026-11-14.md §二 拍板共识 (2026-11-14 用户拍板):
--     A. App 打卡授面 = 全体业务角色 —— checkin.punch.self 授全角色, 排除 supplier (App 登录即拒)
--        与 admin (走 menus=["*"] + PointGate admin 恒通, 不进载体); 未挂组由刀① G5 (CHK-1008)
--        服务端拒, 不按考勤组细分权限点。
--     B. 门户打卡关停 = 撤入口 + 撤权限点 —— attendance.punch.self 从唯一持有者 approval_staff 撤销
--        (链 V112 → V117 → V121 → V157 → V173); 端点保留 + 权限点定义保留 (撤点后非 admin 无点即 403,
--        管理补录口 attendance.punch.edit 另轨不受影响)。
--   双轨纪律 (照 V255 单角色 / V256 多角色样板):
--     sys_role_menu (若依 perms 轨, 粗粒度授权索引) + sys_field_data 载体 points (权威轨, PointGate
--     与 /sysadmin/me 的 can 集来源)。sys_menu 行两处都已存在 (checkin.punch.self = V173 建,
--     attendance.punch.self = V112 建), 本迁移不插菜单行、不删菜单行 —— 删 attendance.punch.self
--     菜单行要重钉金矩阵点数基线, 计划档已拍板「采用保留」。
--   幂等只增/只减同值: sys_role_menu 走 ON CONFLICT DO NOTHING, 载体 A 段 NOT @> 守卫,
--     B 段按数组过滤后仅在确有该点时改写, 重放零副作用。
--   测试库 (Flyway-only 不灌 db/seed/auth.sql) 无角色载体行 → 授权/撤权两段均 0 行 no-op
--     (V235/V256 同款既有语义)。
--   注: 本迁移不改 db/seed/auth.sql —— 「approval_staff 由 V106 迁移建、seed 无此角色」,
--     seed §4 载体行 (= 预置 12 角色快照) 也不含本刀两点 (V255 同款「迁移侧唯一真源」)。
-- =====================================================================

-- ---------- A. App 打卡授面: checkin.punch.self 授全体业务角色 ----------
-- 角色集显式列举 (不用 base <> 'supplier' 泛匹配): 排除 admin 是硬要求, 而 admin 的 base 也是
-- 'admin' 不在 supplier 的射程内 —— 泛匹配会把 admin 载体也追加一遍 (虽无害, 但与「admin 不进载体」
-- 口径相悖, 且 PermissionGoldenMatrix 的 admin 基线与载体口径要对得上)。
-- staff 为 employee 的若依建名旧键 (V4 建名 staff / seed 改名 employee, V235/V256 同口径双写)。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'pm', 'finance', 'pdirector', 'bdirector', 'gm',
                      'employee', 'staff', 'hr', 'pa', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'checkin.punch.self'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["checkin.punch.self"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role
                   WHERE role_key IN ('business', 'pm', 'finance', 'pdirector', 'bdirector', 'gm',
                                      'employee', 'staff', 'hr', 'pa', 'odirector')
                     AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["checkin.punch.self"]'::jsonb;

-- ---------- B. 门户撤点: attendance.punch.self 从 approval_staff 撤销 ----------
-- 唯一持有者 = approval_staff (V112 授, V117/V121/V157/V173 各刀整行重写时保留该点);
-- 其余角色载体从未持有本点 (sys_role_menu 轨也只有 approval_staff 一行), 故按 role_key 精确撤。
DELETE FROM sys_role_menu rm
 USING sys_role r, sys_menu m
 WHERE rm.role_id = r.id AND rm.menu_id = m.id
   AND r.role_key = 'approval_staff'
   AND m.perms = 'attendance.punch.self';

-- 载体 points 移除该点 (jsonb 数组过滤; 未持有时过滤结果与原值相等, 加守卫免无谓写)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         (SELECT COALESCE(jsonb_agg(e), '[]'::jsonb)
            FROM jsonb_array_elements(data->'points') e
           WHERE e <> '"attendance.punch.self"'::jsonb), TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND data->'points' @> '["attendance.punch.self"]'::jsonb;

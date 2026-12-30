-- 修复 V191 绑定面与 /me can 载体不同步 (2026-11-04)
-- V191 把 act:org.position.role 挂进载体树(sys_menu)并按 V189 手法绑了 sys_role_menu,
-- 但 /me 的 can 走 sys_field_data 角色载体 JSON (SysadminStore.roleCarrier) ——
-- act:org.position.role 从未出现在任何角色的 can 里, 「岗位对应角色」按钮与
-- 岗位编辑抽屉的角色字段(同写键 org.position.role)对所有人不可见。
-- 本迁移把 sys_role_menu 里载体尚缺的 act: 点并集追加进各角色载体 points 尾部
-- (保原序, 无 ? 操作符保 JDBC 兼容), 幂等可重跑。
UPDATE sys_field_data fd
SET data = jsonb_set(
    fd.data,
    '{points}',
    fd.data->'points' || (
        SELECT COALESCE(jsonb_agg(DISTINCT m.perms), '[]'::jsonb)
        FROM sys_role_menu rm
        JOIN sys_menu m ON m.id = rm.menu_id
        WHERE rm.role_id = fd.biz_id
          AND m.perms LIKE 'act:%'
          AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements_text(fd.data->'points') e WHERE e = m.perms)
    )
)
WHERE fd.biz_object = 'sysadmin.role'
  AND EXISTS (
    SELECT 1 FROM sys_role_menu rm
    JOIN sys_menu m ON m.id = rm.menu_id
    WHERE rm.role_id = fd.biz_id
      AND m.perms LIKE 'act:%'
      AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements_text(fd.data->'points') e WHERE e = m.perms)
  );

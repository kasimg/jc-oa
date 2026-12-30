-- =====================================================================
-- V375__work_report_personal_center.sql — 工作汇报升个人中心一级菜单配套
--   * work_report_whitelist: 工作汇报白名单 (按员工档长期开关, 免每日提醒与月度结算应交)
--   * 三枚权限点: act:report.viewAll (全员汇报) / act:report.dept (部门汇报) /
--     act:report.whitelist (白名单管理), 挂 page:workreport;
--     默认授: 人力资源总监得 viewAll+whitelist, admin 三枚全给 (admin 基线恒通)
--   * 部门汇报可见范围改由角色权限配置承载: 角色载体 sys_field_data
--     (biz_object=sysadmin.role) data 增 reportDeptIds 数组, 由角色维护权限配置保存;
--     本迁移只建点/授权, 不建按人授权表 (2026-12-25 拍板: 权限点 + 角色多部门范围)
--   幂等: 表 IF NOT EXISTS / 目录 NOT EXISTS / 授权 ON CONFLICT / 载体只增不重
-- =====================================================================

-- ---------- 1. 工作汇报白名单表 ----------
CREATE TABLE IF NOT EXISTS work_report_whitelist (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id           BIGINT      NOT NULL,            -- 白名单员工 hros_employee.id
    employee_name         VARCHAR(64) NOT NULL,            -- 姓名快照 (列表零 join)
    reason                VARCHAR(200),                    -- 加入原因 (可选)
    operator_name         VARCHAR(64) NOT NULL,            -- 加入操作人显示名快照
    removed_operator_name VARCHAR(64),                     -- 移出操作人显示名快照
    removed_at            TIMESTAMPTZ,                     -- 移出时刻
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_work_report_whitelist_employee
    ON work_report_whitelist (employee_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_work_report_whitelist_employee
    ON work_report_whitelist (employee_id);
COMMENT ON TABLE work_report_whitelist IS '工作汇报白名单 (按员工档长期开关, 免每日提醒与月度结算应交)';

-- ---------- 2. 权限点目录 (挂 page:workreport) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.order_num, 1, 0
  FROM sys_menu p,
       (VALUES ('查看全员工作汇报', 'act:report.viewAll', 10),
               ('查看部门工作汇报', 'act:report.dept', 11),
               ('管理工作汇报白名单', 'act:report.whitelist', 12)) AS v(name, perms, order_num)
 WHERE p.perms = 'page:workreport'
   AND NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = v.perms);

-- ---------- 3. 授权: 人力资源总监 (按名称匹配, 默认得全员+白名单) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND TRIM(r.name) = '人力资源总监'
   AND m.perms IN ('act:report.viewAll', 'act:report.whitelist')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["act:report.viewAll", "act:report.whitelist"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND TRIM(r.name) = '人力资源总监'
   AND jsonb_typeof(f.data->'points') = 'array';

-- ---------- 4. 授权: admin (三枚全给; 基线恒通兜底) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND r.role_key = 'admin'
   AND m.perms IN ('act:report.viewAll', 'act:report.dept', 'act:report.whitelist')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(
                   '["act:report.viewAll", "act:report.dept", "act:report.whitelist"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'admin'
   AND jsonb_typeof(f.data->'points') = 'array';
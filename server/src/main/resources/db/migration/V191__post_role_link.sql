-- =====================================================================
-- V191__post_role_link.sql — 刀2 岗位→角色联动 (2026-11-01 拍板, 任务计划刀2 节)
--
--   * sys_post_role: 岗位→角色唯一映射 (一岗一角色, uk 罩未删行);
--     治理面表照 sys_field_data 六字段 + deleted 惯例。
--   * 载体树新 act 点 act:org.position.role (挂 page:hrorg 下) —— 授予面只有
--     权限目录键 (sync.mjs catalog 校验), 新写点必须进树; can 形 org.position.role
--     即写闸点词形 (甲闸 act:role→role 同构)。admin 若依轨同步绑定 (V189 手法)。
--   * 岗位主档补齐: 25 矩阵角色同名岗位缺则建 (hros_position 仅 5 演示岗,
--     仅「运营总监」撞名), 编号 ROLE-POST-01.. 顺延。
--   * 初始映射按名字对齐: 岗位名 = 未删未停用非预置角色名即映射 (25 名单内
--     或环境同名皆可); 生产顺序 = 先 sync.mjs 建角色后部署本迁移 (任务计划记录)。
--
-- =====================================================================

CREATE TABLE sys_post_role (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    post_id    BIGINT        NOT NULL,     -- 岗位 (hros_position.id)
    role_id    BIGINT        NOT NULL,     -- 角色 (sys_role.id)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_post_role_post ON sys_post_role (post_id) WHERE deleted = FALSE;
COMMENT ON TABLE sys_post_role IS '岗位→角色唯一映射 (刀2 联动真值; 一岗一角色)';

-- ---------- 载体树 act 点 (免 id, 挂 page:hrorg 下; V189 手法) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '岗位对应角色维护', 2, NULL, NULL, 'act:org.position.role', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:hrorg'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:org.position.role');

-- admin 若依 perms 轨同步绑定 (V189 手法; 业务角色零预授权, 授予走矩阵 sync)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms = 'act:org.position.role'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 岗位主档补齐: 25 矩阵角色同名岗位缺则建 ----------
INSERT INTO hros_position (name, job_title_number, status, open_date)
SELECT v.name, v.number, 1, CURRENT_DATE
  FROM (VALUES ('总经办',       'ROLE-POST-01'),
               ('总账会计',     'ROLE-POST-02'),
               ('现金会计',     'ROLE-POST-03'),
               ('财务专员',     'ROLE-POST-04'),
               ('IT总监',       'ROLE-POST-05'),
               ('IT经理',       'ROLE-POST-06'),
               ('IT工程师',     'ROLE-POST-07'),
               ('项目总监',     'ROLE-POST-08'),
               ('运营总监',     'ROLE-POST-09'),
               ('项目经理',     'ROLE-POST-10'),
               ('项目助理',     'ROLE-POST-11'),
               ('人力资源总监', 'ROLE-POST-12'),
               ('HRM',          'ROLE-POST-13'),
               ('HR',           'ROLE-POST-14'),
               ('商务总监',     'ROLE-POST-15'),
               ('商务经理',     'ROLE-POST-16'),
               ('商务助理',     'ROLE-POST-17'),
               ('采购经理',     'ROLE-POST-18'),
               ('采购专员',     'ROLE-POST-19'),
               ('基地负责人',   'ROLE-POST-20'),
               ('运营主管',     'ROLE-POST-21'),
               ('运营组长',     'ROLE-POST-22'),
               ('培训师',       'ROLE-POST-23'),
               ('质检员',       'ROLE-POST-24'),
               ('标注员',       'ROLE-POST-25')) AS v(name, number)
 WHERE NOT EXISTS (SELECT 1 FROM hros_position p
                    WHERE p.name = v.name AND p.deleted = FALSE);

-- ---------- 初始映射: 岗位名 = 未删未停用非预置角色名, 名字对齐 ----------
INSERT INTO sys_post_role (post_id, role_id)
SELECT p.id, r.id
  FROM hros_position p
  JOIN sys_role r ON r.name = p.name AND r.deleted = FALSE
                 AND r.is_preset = FALSE AND r.status = 0
 WHERE p.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_post_role x
                    WHERE x.post_id = p.id AND x.deleted = FALSE);

-- =====================================================================
-- V106__hros_approval_user_login_fix.sql — 审批演示用户可登录修正 (冒烟缺口回填)
--   背景: V105 种子用户口令列是「恒不匹配」桩哈希 (SystemConstants.DUMMY_PASSWORD_HASH
--   同值), 不可登录 → 「以审批人身份登录处理待办」从未端到端验证 (APR-1060/1040 只靠
--   代码门把持)。V105 已应用入库, 按让号纪律走新增迁移修正, 不改历史迁移。
--   1) 三个演示用户换真 bcrypt 哈希 (统一口令 Approve2026, 沙箱演示专用, 非真实凭据);
--   2) 新建「审批协作」自定义角色 (base 缺落 employee 基线) + 三个权限点
--      (menu:approval 页面可见 / approval.form.apply / approval.form.review 写点),
--      挂 sys_menu→sys_role_menu→sys_user_role 既有 RBAC 链 (红线: 不造平行权限表);
--   3) 绑定三个演示用户 —— 冒烟得以用第二人登录跑真实 同意/驳回/撤销/APR-1060。
--   admin 不受影响 (PointGate admin 基线恒通, 读键 readAcl=["*"] 登录即可读)。
-- =====================================================================

-- 1) 口令换 bcrypt('Approve2026') (与登录侧 PasswordEncoder 同款哈希算法, strength 10)
UPDATE sys_user
   SET password = '$2a$10$YYjSorpk1gHAGEak5FbitOCkZX27rAzygdoZCwAObcGtr3BKHDk6q',
       remark   = '演示: 审批域用户 (可登录, 演示口令 Approve2026)'
 WHERE username IN ('seed_apr01', 'seed_apr02', 'seed_apr03');

-- 2) 权限点进 sys_menu 树 (页面级 menu:approval + 两枚写点按钮行, 照 V4 结构先例)
-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES (0, '审批中心', 1, '/approval', 'hros/approval/index', 'menu:approval', 15, 0, 0);

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '发起审批', 2, 'approval.form.apply', 10 FROM sys_menu m WHERE m.perms = 'menu:approval';

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '审批处理', 2, 'approval.form.review', 20 FROM sys_menu m WHERE m.perms = 'menu:approval';

-- 3) 自定义角色 (is_preset=false → baseOf 缺落 employee 基线, 非 admin 走真实点闸)
-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
-- 下限 12 = auth.sql §2 硬编码角色段顶 (pa=11/odirector=12, OVERRIDING SYSTEM VALUE):
-- 序列角色 id 一律从 13 起, 否则 approval_staff 会落进 11 被 auth.sql upsert pa 整行覆盖
SELECT setval('sys_role_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_role), 12));

INSERT INTO sys_role (name, role_key, order_num, data_scope, status, is_preset, remark)
VALUES ('审批协作', 'approval_staff', 150, 1, 0, FALSE,
        '演示: 审批域可登录用户角色 (发起/处理审批 + 审批中心菜单), V106 随登录修正播种');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms IN ('menu:approval', 'approval.form.apply', 'approval.form.review');

-- 4) 三个演示用户挂该角色 (一期单选, 每人恰一行绑定)
INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
  FROM sys_user u, sys_role r
 WHERE u.username IN ('seed_apr01', 'seed_apr02', 'seed_apr03')
   AND r.role_key = 'approval_staff';

-- =====================================================================
-- V342__hr_director_hr_center_perms_grant.sql — 人力资源总监补齐人力资源管理中心缺失权限
--
--   背景 (2026-12-23 生产只读差集): 「人力资源总监」角色 (生产/测试库为矩阵同步自定义角色,
--   role_key 非 hr) 在人力资源管理中心下缺:
--     * 电子合同/行政资产 两个侧栏入口的菜单键与目录点 (目录原无 menu:/page:econtract|adminasset)
--     * 审批中心 3 个目录点 menu:approval / approval.form.apply / approval.form.review
--     * 后端写闸点 39 个 (org/personnel/attendance/recruitment/approval/econtract/social/adminasset;
--       其中 personnel.employee.edit / attendance.leave.manage / attendance.balance.edit 已由
--       V338-V340 备好, 本迁移按同口径幂等纳入)
--     * 考勤管理页打卡参数按钮消费的 act:dict 点
--   本迁移补目录点 (migration + seed §25 同值双写), 并按角色名 TRIM 匹配给「人力资源总监」
--   追加 sys_field_data 载体 points + sys_role_menu 索引; 幂等只增, 其它角色/点位不动。
--   注: attendance.punch.self / attendance.confirm.self / approval.form.apply / approval.form.review
--   目录既有 raw 行走原样授予; 其余新点用 act: 前缀 (前端 /me can 剥前缀后可判)。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

-- ---------- 1. 电子合同 / 行政资产 菜单与页面节点 (挂人事目录组 grp:G4) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num)
SELECT g.id, '电子合同', 1, '/econtract', 'M90', 'menu:econtract', 160
  FROM sys_menu g
 WHERE g.perms = 'grp:G4'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:econtract');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '电子合同', 1, 'page:econtract', 0
  FROM sys_menu m
 WHERE m.perms = 'menu:econtract'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:econtract');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, order_num)
SELECT g.id, '行政资产', 1, '/adminasset', 'M91', 'menu:adminasset', 170
  FROM sys_menu g
 WHERE g.perms = 'grp:G4'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:adminasset');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '行政资产', 1, 'page:adminasset', 0
  FROM sys_menu m
 WHERE m.perms = 'menu:adminasset'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:adminasset');

-- ---------- 2. 按钮权限点目录行 (act: 前缀, 挂对应页面/菜单; 幂等只增) ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, v.name, 2, v.perms, v.order_num
  FROM (VALUES
    ('act:org.category.edit', 'page:hrorg', '维护职位分类', 200),
    ('act:org.department.edit', 'page:hrorg', '维护组织架构与部门', 210),
    ('act:org.empTags.edit', 'page:hrorg', '维护员工标签', 220),
    ('act:org.jobsystem.edit', 'page:hrorg', '维护职级体系', 230),
    ('act:org.level.edit', 'page:hrorg', '维护职级通道与职等', 240),
    ('act:org.position.edit', 'page:hrorg', '维护职位与导入导出', 250),
    ('act:org.workplace.edit', 'page:hrorg', '维护工作地点与工作区域', 260),
    ('act:personnel.employee.edit', 'page:hr', '维护员工信息', 35),
    ('act:personnel.contract.edit', 'page:hr', '维护员工合同', 40),
    ('act:personnel.leave.edit', 'page:hr', '办理员工离职', 45),
    ('act:personnel.transfer.edit', 'page:hr', '办理员工异动', 50),
    ('act:attendance.leave.manage', 'page:hrleave', '维护假期配置与方案', 40),
    ('act:attendance.balance.edit', 'page:hrleave', '维护假期余额额度', 41),
    ('act:attendance.adjust.edit', 'page:attend', '调整日结考勤', 200),
    ('act:attendance.cardpoint.edit', 'page:attend', '维护打卡地点', 210),
    ('act:attendance.cardwifi.edit', 'page:attend', '维护打卡 WiFi', 220),
    ('act:attendance.daily.recalc', 'page:attend', '考勤日结重算', 230),
    ('act:attendance.group.edit', 'page:attend', '维护考勤组', 240),
    ('act:attendance.holiday.edit', 'page:attend', '维护节假日', 250),
    ('act:attendance.member.edit', 'page:attend', '维护考勤组成员', 260),
    ('act:attendance.monthly.cancel', 'page:attend', '取消考勤月报确认', 270),
    ('act:attendance.monthly.recalc', 'page:attend', '考勤月报重算与导出', 280),
    ('act:attendance.punch.edit', 'page:attend', '补录与维护打卡记录', 290),
    ('act:attendance.simulate.edit', 'page:attend', '打卡模拟（管理端）', 300),
    ('act:attendance.shift.edit', 'page:hrshift', '维护班次', 20),
    ('act:attendance.schedule.edit', 'page:hrshift', '维护排班与周期计划', 30),
    ('act:recruitment.candidate.edit', 'page:hrhire', '维护招聘候选人', 30),
    ('act:recruitment.channel.edit', 'page:hrhire', '维护招聘渠道', 40),
    ('act:recruitment.interview.edit', 'page:hrhire', '维护面试记录', 50),
    ('act:recruitment.job.edit', 'page:hrhire', '维护招聘职位', 60),
    ('act:recruitment.offer.edit', 'page:hrhire', '维护录用与 Offer', 70),
    ('act:recruitment.talentpool.edit', 'page:hrhire', '维护人才库', 80),
    ('act:approval.form.backfill', 'menu:approval', '审批历史补录', 30),
    ('act:approval.handover.edit', 'menu:approval', '审批流程交接', 40),
    ('act:econtract.edit', 'page:econtract', '维护电子合同台账', 0),
    ('act:social.edit', 'page:hrsi', '维护社保公积金记录', 30),
    ('act:adminasset.edit', 'page:adminasset', '维护行政资产台账', 0)
  ) AS v(perms, parent_perms, name, order_num)
  JOIN sys_menu p ON p.perms = v.parent_perms
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = v.perms);

-- ---------- 3. 人力资源总监授权: sys_role_menu 粗粒度索引 ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN sys_menu m ON m.perms IN (
    'menu:econtract', 'page:econtract', 'menu:adminasset', 'page:adminasset',
    'act:org.category.edit', 'act:org.department.edit', 'act:org.empTags.edit',
    'act:org.jobsystem.edit', 'act:org.level.edit', 'act:org.position.edit',
    'act:org.workplace.edit',
    'act:personnel.employee.edit', 'act:personnel.contract.edit',
    'act:personnel.leave.edit', 'act:personnel.transfer.edit',
    'act:attendance.adjust.edit', 'act:attendance.balance.edit',
    'act:attendance.cardpoint.edit', 'act:attendance.cardwifi.edit',
    'act:attendance.daily.recalc', 'act:attendance.group.edit',
    'act:attendance.holiday.edit', 'act:attendance.leave.manage',
    'act:attendance.member.edit', 'act:attendance.monthly.cancel',
    'act:attendance.monthly.recalc', 'act:attendance.punch.edit',
    'act:attendance.schedule.edit', 'act:attendance.shift.edit',
    'act:attendance.simulate.edit',
    'attendance.confirm.self', 'attendance.punch.self',
    'act:recruitment.candidate.edit', 'act:recruitment.channel.edit',
    'act:recruitment.interview.edit', 'act:recruitment.job.edit',
    'act:recruitment.offer.edit', 'act:recruitment.talentpool.edit',
    'menu:approval', 'approval.form.apply', 'approval.form.review',
    'act:approval.form.backfill', 'act:approval.handover.edit',
    'act:econtract.edit', 'act:social.edit', 'act:adminasset.edit',
    'act:dict'
  )
 WHERE TRIM(r.name) = '人力资源总监'
   AND r.deleted = FALSE
   AND (m.status IS NULL OR m.status = 0)
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 4. 人力资源总监授权: sys_field_data 载体 points (权威轨, 幂等补缺) ----------
UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('[
                 "menu:econtract", "page:econtract", "menu:adminasset", "page:adminasset",
                 "act:org.category.edit", "act:org.department.edit", "act:org.empTags.edit",
                 "act:org.jobsystem.edit", "act:org.level.edit", "act:org.position.edit",
                 "act:org.workplace.edit",
                 "act:personnel.employee.edit", "act:personnel.contract.edit",
                 "act:personnel.leave.edit", "act:personnel.transfer.edit",
                 "act:attendance.adjust.edit", "act:attendance.balance.edit",
                 "act:attendance.cardpoint.edit", "act:attendance.cardwifi.edit",
                 "act:attendance.daily.recalc", "act:attendance.group.edit",
                 "act:attendance.holiday.edit", "act:attendance.leave.manage",
                 "act:attendance.member.edit", "act:attendance.monthly.cancel",
                 "act:attendance.monthly.recalc", "act:attendance.punch.edit",
                 "act:attendance.schedule.edit", "act:attendance.shift.edit",
                 "act:attendance.simulate.edit",
                 "attendance.confirm.self", "attendance.punch.self",
                 "act:recruitment.candidate.edit", "act:recruitment.channel.edit",
                 "act:recruitment.interview.edit", "act:recruitment.job.edit",
                 "act:recruitment.offer.edit", "act:recruitment.talentpool.edit",
                 "menu:approval", "approval.form.apply", "approval.form.review",
                 "act:approval.form.backfill", "act:approval.handover.edit",
                 "act:econtract.edit", "act:social.edit", "act:adminasset.edit",
                 "act:dict"
               ]'::jsonb) AS v(k)
              WHERE NOT (f.data->'points') @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND TRIM(r.name) = '人力资源总监'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array';
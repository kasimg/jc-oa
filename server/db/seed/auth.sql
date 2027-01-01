-- =====================================================================
-- db/seed/auth.sql — D-auth 域自带 seed (Flyway 范围外; 业务演示数据禁进 db/migration/)
-- 由脚本自前端 mock 单源 src/data/{perm-tree,sysadmin}.ts + docs/api-samples 抓包生成。
-- 装载: psql "postgresql://oa@127.0.0.1:15432/<库>" -v ON_ERROR_STOP=1 -f db/seed/auth.sql
--
-- 落库内容 (六段):
--   1 预置 role_key 改名对齐抓包 (V4 project-director/business-director/staff → pdirector/bdirector/employee)
--   2 12 角色行 (沿用 V4 角色 id 1..10, 自定义 pa=11 父 employee; P1 新增运营总监 odirector=12)
--   3 sys_menu 权限功能点目录 220 节点基数 + §3 尾追加块 (AB8 资产看板两行/KB2 公司资料四行,
--     M2 菜单合一: 原「系统配置」子树退役, id 1211/1212/1216/1217
--     不复用; 1213-1215 活点 dict/channel/tag 并入 1219 page:sysadmin 名下; 旧「id=1000+前序下标」
--     注记自 M2 起不再逐点成立, id 以本文件为准),
--     perms = 抓包功能点 k (grp:/menu:/page:/act:), component = 原站 menuTree 代理键 (G1/M02…),
--     order_num = 抓包 ord (仅目录/菜单行有值, 页面/按钮行 0; 兄弟序与抓包 ord 同序已校验),
--     menu_type 0 目录 / 1 菜单与页面 / 2 按钮, visible = 目录与菜单显示、页面与按钮隐藏
--   4 sys_field_data 载体 biz_object='sysadmin.role': data = {"base":基线 code,"points":[抓包原序]}
--     (sys_role 无 base 列; sys_role_menu 因 append-only + uk(role_id,menu_id) 表达不了「取消勾选」,
--      故点集以本载体为权威, 读接口直出原序 —— 见 docs/api-contracts/auth.md §2 末)
--   5 sys_role_menu 追加式授权 (供 PermissionService 粗粒度 @PreAuthorize; 只增不删)
--   6 34 演示账号 + sys_field_data biz_object='sysadmin.account' 载体 (留痕 logs / createdBy 显示名)
--     + sys_user_role 绑定 (一期单选)
--
-- 边界: admin 行绝不在此 (底座 AdminBootstrapRunner 首启按 ADMIN_INIT_PASSWORD 创建;
--       本脚本先跑再首启 = admin 由启动器补建, 先首启再跑 = admin 已在库, 两种顺序都可用)。
-- 幂等: 全部 INSERT ... ON CONFLICT DO NOTHING / DO UPDATE, 零 DELETE, 可重放。
-- 口令: 演示账号统一 dev 冒烟口令 DevSmoke123 (BCrypt), must_change_password=FALSE — 仅 dev 库,
--       禁用于 staging/prod (裁决点见契约 §5-D1)。
-- =====================================================================

-- ---------- 1. 预置角色改名 (全仓无按这三个 key 硬编码的 Java, 见契约 §5-C7) ----------
UPDATE sys_role SET role_key = 'pdirector' WHERE role_key = 'project-director';
UPDATE sys_role SET role_key = 'bdirector' WHERE role_key = 'business-director';
UPDATE sys_role SET role_key = 'employee'  WHERE role_key = 'staff';

-- ---------- 2. 12 角色 (P1 新增运营总监 odirector=12) ----------
INSERT INTO sys_role (id, name, role_key, order_num, data_scope, parent_id, is_preset, status, remark)
OVERRIDING SYSTEM VALUE VALUES
    (2, '商务专员', 'business', 10, 1, NULL, true, 0, NULL),
    (3, '项目经理', 'pm', 20, 5, NULL, true, 0, NULL),
    (4, '供应商', 'supplier', 30, 5, NULL, true, 0, NULL),
    (5, '财务', 'finance', 40, 1, NULL, true, 0, NULL),
    (1, '管理员', 'admin', 50, 1, NULL, true, 0, NULL),
    (6, '项目总监', 'pdirector', 60, 1, NULL, true, 0, NULL),
    (7, '商务总监', 'bdirector', 70, 1, NULL, true, 0, NULL),
    (8, '总经办', 'gm', 80, 1, NULL, true, 0, NULL),
    (10, '人事', 'hr', 90, 1, NULL, true, 0, NULL),
    (9, '员工', 'employee', 100, 5, NULL, true, 0, NULL),
    (11, '项目助理', 'pa', 110, 5, 9, false, 0, '员工自助 + 项目列表/详情查看'),
    (12, '运营总监', 'odirector', 65, 1, NULL, true, 0, 'P1 三总监并集快照, 与商务总监/总经办同点集')
ON CONFLICT (id) DO UPDATE SET
    name = EXCLUDED.name, role_key = EXCLUDED.role_key, order_num = EXCLUDED.order_num,
    data_scope = EXCLUDED.data_scope, parent_id = EXCLUDED.parent_id,
    is_preset = EXCLUDED.is_preset, status = EXCLUDED.status, remark = EXCLUDED.remark;
SELECT setval(pg_get_serial_sequence('sys_role', 'id'), GREATEST((SELECT MAX(id) FROM sys_role), 12));

-- 资产管理员 (assetadmin, 固资数据权限刀 2026-12-17): 迁移 V326 已按 role_key 播种 (序列 id 随
-- 库 env 变, 不硬编码 id 以免撞 V106 approval_staff 的 id 13); seed 侧按 role_key 幂等补行。
INSERT INTO sys_role (name, role_key, order_num, data_scope, parent_id, is_preset, status, remark)
SELECT '资产管理员', 'assetadmin', 120, 5, NULL, true, 0, '固资数据权限刀: 资产职能角色, 数据范围挂账号档 (sys_user.data_scope)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_key = 'assetadmin' AND deleted = FALSE);

-- ---------- 3. sys_menu 权限功能点目录 (220 节点, M2 菜单合一后) ----------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 'grid', 10, 0, 0),
    (1001, 1000, '员工中心', 1, 'mine', 'M23', 'menu:mine', 'id', 10, 0, 0),
    (1002, 1001, '我的信息 / 我要办 / 我的假期 / 开具证明', 1, NULL, NULL, 'page:mine', NULL, 0, 1, 0),
    (1003, 1002, '提交本人资料变更申请（v21）', 2, NULL, NULL, 'act:profile.apply', NULL, 0, 1, 0),
    (1004, 1002, '申请开具在职 / 收入证明（v21）', 2, NULL, NULL, 'act:cert.apply', NULL, 0, 1, 0),
    (1005, 1000, '工作台', 1, 'dashboard', 'M01', 'menu:dashboard', 'grid', 20, 0, 0),
    (1006, 1005, '工作台首页', 1, NULL, NULL, 'page:dashboard', NULL, 0, 1, 0),
    (1007, 1000, '客户管理', 1, 'customers', 'M02', 'menu:customers', 'users', 30, 0, 0),
    (1008, 1007, '客户列表', 1, NULL, NULL, 'page:customers', NULL, 0, 1, 0),
    (1009, 1007, '客户详情', 1, NULL, NULL, 'page:customer', NULL, 0, 1, 0),
    (1010, 1009, '新建 / 编辑客户', 2, NULL, NULL, 'act:customer.edit', NULL, 0, 1, 0),
    (1011, 1000, '客户合同', 1, 'contracts', 'M81', 'menu:contracts', 'receipt', 40, 0, 0),
    (1012, 1011, '合同台账 / 要盯的合同', 1, NULL, NULL, 'page:contracts', NULL, 0, 1, 0),
    (1013, 1012, '新建 / 编辑客户合同与收款节点（状态由日期算，不手改）', 2, NULL, NULL, 'act:contract.edit', NULL, 0, 1, 0),
    (1014, 1000, '项目管理', 1, 'projects', 'M03', 'menu:projects', 'folder', 50, 0, 0),
    (1015, 1014, '项目列表', 1, NULL, NULL, 'page:projects', NULL, 0, 1, 0),
    (1016, 1015, '新建项目', 2, NULL, NULL, 'act:project.create', NULL, 0, 1, 0),
    (1017, 1014, '项目详情', 1, NULL, NULL, 'page:project', NULL, 0, 1, 0),
    (1018, 1017, '维护计价配置', 2, NULL, NULL, 'act:project.price', NULL, 0, 1, 0),
    (1019, 1017, '维护供应商与计价明细', 2, NULL, NULL, 'act:project.party', NULL, 0, 1, 0),
    (1020, 1017, '维护量', 2, NULL, NULL, 'act:project.qty', NULL, 0, 1, 0),
    (1021, 1017, '填报日报', 2, NULL, NULL, 'act:project.daily', NULL, 0, 1, 0),
    (1022, 1017, '维护验收环节 / 基础信息', 2, NULL, NULL, 'act:project.stages', NULL, 0, 1, 0),
    (1023, 1017, '维护要求的准确率', 2, NULL, NULL, 'act:project.accuracy', NULL, 0, 1, 0),
    (1024, 1017, '状态：试标中 → 执行中 / 终止', 2, NULL, NULL, 'act:status.exec', NULL, 0, 1, 0),
    (1025, 1017, '状态：执行中 → 已验收', 2, NULL, NULL, 'act:status.accept', NULL, 0, 1, 0),
    (1026, 1017, '状态：已验收 → 已对账', 2, NULL, NULL, 'act:status.recon', NULL, 0, 1, 0),
    (1027, 1017, '状态：已对账 → 已开票', 2, NULL, NULL, 'act:status.invoice', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1028, 1017, '状态：已开票 → 已收款', 2, NULL, NULL, 'act:status.paid', NULL, 0, 1, 0),
    (1029, 1000, '项目进度看板', 1, 'board', 'M04', 'menu:board', 'target', 60, 0, 0),
    (1030, 1029, '进度看板', 1, NULL, NULL, 'page:board', NULL, 0, 1, 0),
    (1031, 1000, '项目收支看板', 1, 'boardfin', 'M05', 'menu:boardfin', 'chart', 70, 0, 0),
    (1032, 1031, '收支看板', 1, NULL, NULL, 'page:boardfin', NULL, 0, 1, 0),
    (1033, 1000, '供应商管理', 1, 'suppliers', 'M06', 'menu:suppliers', 'truck', 80, 0, 0),
    (1034, 1033, '供应商列表', 1, NULL, NULL, 'page:suppliers', NULL, 0, 1, 0),
    (1035, 1033, '供应商详情', 1, NULL, NULL, 'page:supplier', NULL, 0, 1, 0),
    (1036, 1035, '维护供应商主档', 2, NULL, NULL, 'act:supplier.edit', NULL, 0, 1, 0),
    (1037, 1035, '供应商自助维护', 2, NULL, NULL, 'act:supplier.selfEdit', NULL, 0, 1, 0),
    (1038, 1035, '发起合同', 2, NULL, NULL, 'act:contract.start', NULL, 0, 1, 0),
    (1039, 1035, '合同：供应商确认', 2, NULL, NULL, 'act:contract.supConfirm', NULL, 0, 1, 0),
    (1040, 1035, '合同：人事确认', 2, NULL, NULL, 'act:contract.hrConfirm', NULL, 0, 1, 0),
    (1041, 1000, '结算管理', 1, 'settle', 'M07', 'menu:settle', 'receipt', 90, 0, 0),
    (1042, 1041, '结算申请 / 结算单', 1, NULL, NULL, 'page:settle', NULL, 0, 1, 0),
    (1043, 1042, '发起结算申请', 2, NULL, NULL, 'act:settle.apply', NULL, 0, 1, 0),
    (1044, 1042, '结算申请：商务审批', 2, NULL, NULL, 'act:settle.bizApprove', NULL, 0, 1, 0),
    (1045, 1042, '结算申请：供应商确认', 2, NULL, NULL, 'act:settle.confirm', NULL, 0, 1, 0),
    (1046, 1042, '结算申请：总经理审批', 2, NULL, NULL, 'act:settle.approve', NULL, 0, 1, 0),
    (1047, 1042, '结算申请：财务审批', 2, NULL, NULL, 'act:settle.finApprove', NULL, 0, 1, 0),
    (1048, 1042, '驳回', 2, NULL, NULL, 'act:settle.reject', NULL, 0, 1, 0),
    (1050, 1042, '执行付款', 2, NULL, NULL, 'act:settle.pay', NULL, 0, 1, 0),
    (1051, 1042, '催促', 2, NULL, NULL, 'act:settle.urge', NULL, 0, 1, 0),
    (1052, 1042, '结算单：生成', 2, NULL, NULL, 'act:bill.gen', NULL, 0, 1, 0),
    (1053, 1042, '结算单：上传盖章件 / 发票', 2, NULL, NULL, 'act:bill.upload', NULL, 0, 1, 0),
    (1054, 1042, '结算单：财务确认', 2, NULL, NULL, 'act:bill.confirm', NULL, 0, 1, 0),
    (1055, 1042, '待付款备注', 2, NULL, NULL, 'act:bill.note', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1056, 1000, '知识库', 1, 'kb', 'M80', 'menu:kb', 'folder', 100, 0, 0),
    (1057, 1056, '知识条目 / 判例问答 / 阅读追踪', 1, NULL, NULL, 'page:kb', NULL, 0, 1, 0),
    (1058, 1057, '写规范与发版本（已发布的版本不可改，只能发新版）', 2, NULL, NULL, 'act:kb.edit', NULL, 0, 1, 0),
    (1059, 1057, '回答判例并定论（定论会被拿去判质检）', 2, NULL, NULL, 'act:kb.answer', NULL, 0, 1, 0),
    (1060, 0, '财务', 0, '', 'G2', 'grp:G2', 'wallet', 20, 0, 0),
    (1061, 1060, '收款管理 AR', 1, 'ar', 'M10', 'menu:ar', 'wallet', 10, 0, 0),
    (1062, 1061, '收款管理', 1, NULL, NULL, 'page:ar', NULL, 0, 1, 0),
    (1063, 1062, '录入应收', 2, NULL, NULL, 'act:ar.entry', NULL, 0, 1, 0),
    (1064, 1062, '开票登记', 2, NULL, NULL, 'act:ar.invoice', NULL, 0, 1, 0),
    (1065, 1062, '回款登记', 2, NULL, NULL, 'act:ar.receipt', NULL, 0, 1, 0),
    (1066, 1062, '催收', 2, NULL, NULL, 'act:dunning', NULL, 0, 1, 0),
    (1067, 1060, '付款管理 AP', 1, 'ap', 'M11', 'menu:ap', 'send', 20, 0, 0),
    (1068, 1067, '付款管理', 1, NULL, NULL, 'page:ap', NULL, 0, 1, 0),
    (1069, 1068, '执行付款', 2, NULL, NULL, 'act:ap.pay', NULL, 0, 1, 0),
    (1070, 1060, '银行流水', 1, 'bank', 'M12', 'menu:bank', 'bank', 30, 0, 0),
    (1071, 1070, '银行流水', 1, NULL, NULL, 'page:bank', NULL, 0, 1, 0),
    (1072, 1071, '拉取流水', 2, NULL, NULL, 'act:bank.pull', NULL, 0, 1, 0),
    (1073, 1071, '流水解析：退款确认 / 贷款拆分 / 双分类确认', 2, NULL, NULL, 'act:bank.classify', NULL, 0, 1, 0),
    (1074, 1071, '维护银行解析规则', 2, NULL, NULL, 'act:bank.rule', NULL, 0, 1, 0),
    (1075, 1071, '导入批次：上传 / 确认剔除 / 落表', 2, NULL, NULL, 'act:bank.import', NULL, 0, 1, 0),
    (1076, 1071, '支出核销：候选确认 / 补挂 / 解除（v12）', 2, NULL, NULL, 'act:flow.match', NULL, 0, 1, 0),
    (1077, 1060, '成本管理', 1, 'cost', 'M13', 'menu:cost', 'chart', 40, 0, 0),
    (1078, 1077, '成本管理', 1, NULL, NULL, 'page:cost', NULL, 0, 1, 0),
    (1079, 1078, '维护成本', 2, NULL, NULL, 'act:cost.edit', NULL, 0, 1, 0),
    (1080, 1060, '票据管理', 1, 'invoices', 'M14', 'menu:invoices', 'receipt', 50, 0, 0),
    (1081, 1080, '票据中心', 1, NULL, NULL, 'page:invoices', NULL, 0, 1, 0),
    (1082, 1060, '财务看板', 1, 'finboard', 'M15', 'menu:finboard', 'chart', 60, 0, 0),
    (1083, 1082, '财务看板', 1, NULL, NULL, 'page:finboard', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1084, 1060, '报销管理', 1, 'reim', 'M16', 'menu:reim', 'wallet', 70, 0, 0),
    (1085, 1084, '报销申请 / 审批', 1, NULL, NULL, 'page:reim', NULL, 0, 1, 0),
    (1086, 1085, '发起报销（必须上传发票）', 2, NULL, NULL, 'act:reim.apply', NULL, 0, 1, 0),
    (1087, 1085, '报销：财务审批（定用途 + 打款备注）', 2, NULL, NULL, 'act:reim.finance', NULL, 0, 1, 0),
    (1088, 1085, '报销：总经理审批', 2, NULL, NULL, 'act:reim.gm', NULL, 0, 1, 0),
    (1089, 1085, '报销：标记已打款', 2, NULL, NULL, 'act:reim.pay', NULL, 0, 1, 0),
    (1090, 1060, '支出分类', 1, 'exptree', 'M17', 'menu:exptree', 'tag', 80, 0, 0),
    (1091, 1090, '分类树 / 备注映射', 1, NULL, NULL, 'page:exptree', NULL, 0, 1, 0),
    (1092, 1091, '维护支出分类树', 2, NULL, NULL, 'act:exp.tree', NULL, 0, 1, 0),
    (1093, 1091, '维护备注映射', 2, NULL, NULL, 'act:exp.map', NULL, 0, 1, 0),
    (1094, 1060, '公司账户', 1, 'coacct', 'M18', 'menu:coacct', 'bank', 90, 0, 0),
    (1095, 1094, '公司账户维护', 1, NULL, NULL, 'page:coacct', NULL, 0, 1, 0),
    (1096, 1095, '维护公司账户', 2, NULL, NULL, 'act:coacct.edit', NULL, 0, 1, 0),
    (1097, 1060, '工资条', 1, 'payroll', 'M19', 'menu:payroll', 'receipt', 100, 0, 0),
    (1098, 1097, '工资表 / 工资条', 1, NULL, NULL, 'page:payroll', NULL, 0, 1, 0),
    (1099, 1098, '维护工资表（固定 / 可变）', 2, NULL, NULL, 'act:salary.edit', NULL, 0, 1, 0),
    (1100, 1098, '工资表模板导入', 2, NULL, NULL, 'act:salary.import', NULL, 0, 1, 0),
    (1101, 1098, '批量发送工资条', 2, NULL, NULL, 'act:salary.send', NULL, 0, 1, 0),
    (1102, 1098, '本人工资条审批', 2, NULL, NULL, 'act:payslip.approve', NULL, 0, 1, 0),
    (1103, 1098, '工资代付款：生成记录 / 确认打款结果（v13）', 2, NULL, NULL, 'act:salary.pay', NULL, 0, 1, 0),
    (1104, 1098, '维护薪酬带宽（序列 × 职级 的下限/中位/上限）', 2, NULL, NULL, 'act:pay.grade', NULL, 0, 1, 0),
    (1105, 1098, '办理调薪（改基本工资/岗位津贴/绩效，强制留痕）', 2, NULL, NULL, 'act:salary.adjust', NULL, 0, 1, 0),
    (1106, 1098, '维护薪资项与算薪公式（受控表达式，不是脚本）', 2, NULL, NULL, 'act:pay.item', NULL, 0, 1, 0),
    (1107, 1060, '研发项目', 1, 'rdproj', 'M21', 'menu:rdproj', 'target', 110, 0, 0),
    (1108, 1107, '研发项目 / 工时 / 研发工资', 1, NULL, NULL, 'page:rdproj', NULL, 0, 1, 0),
    (1109, 1108, '维护研发项目与组长', 2, NULL, NULL, 'act:rd.proj', NULL, 0, 1, 0),
    (1110, 1108, '维护研发人员基础信息', 2, NULL, NULL, 'act:rd.staff', NULL, 0, 1, 0),
    (1111, 1108, '发起非研发时间申请', 2, NULL, NULL, 'act:rd.nondev.start', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1112, 1108, '非研发时间：项目总监审批', 2, NULL, NULL, 'act:rd.nondev.approve', NULL, 0, 1, 0),
    (1113, 1108, '立项批准与结题验收', 2, NULL, NULL, 'act:rd.close', NULL, 0, 1, 0),
    (1114, 0, '人事', 0, '', 'G4', 'grp:G4', 'users', 30, 0, 0),
    (1115, 1114, '人事待办', 1, 'hrtodo', 'M40', 'menu:hrtodo', 'bell', 10, 0, 0),
    (1116, 1115, '合同 / 试用期到期待办', 1, NULL, NULL, 'page:hrtodo', NULL, 0, 1, 0),
    (1117, 1114, '员工档案', 1, 'hr', 'M22', 'menu:hr', 'users', 20, 0, 0),
    (1118, 1117, '花名册 / 人事异动 / 数据缺口', 1, NULL, NULL, 'page:hr', NULL, 0, 1, 0),
    (1119, 1118, '维护员工档案（部门 / 职位 / 状态 / 入离职）', 2, NULL, NULL, 'act:hr.edit', NULL, 0, 1, 0),
    (1120, 1118, '办理人事异动（入职 / 转正 / 调岗 / 离职）', 2, NULL, NULL, 'act:hr.change', NULL, 0, 1, 0),
    (1121, 1114, '组织架构', 1, 'hrorg', 'M41', 'menu:hrorg', 'folder', 30, 0, 0),
    (1122, 1121, '部门树 / 岗位职级', 1, NULL, NULL, 'page:hrorg', NULL, 0, 1, 0),
    (1123, 1122, '维护组织架构与岗位职级（v19）', 2, NULL, NULL, 'act:hr.post', NULL, 0, 1, 0),
    (1124, 1114, '考勤管理', 1, 'attend', 'M20', 'menu:attend', 'clock', 40, 0, 0),
    (1125, 1124, '月报列表 / 假勤明细', 1, NULL, NULL, 'page:attend', NULL, 0, 1, 0),
    (1126, 1125, '维护考勤规则与人员绑定', 2, NULL, NULL, 'act:att.rule', NULL, 0, 1, 0),
    (1127, 1125, '导入企微考勤表（过渡手段，v26 起以系统自采集为准）', 2, NULL, NULL, 'act:att.import', NULL, 0, 1, 0),
    (1128, 1125, '维护考勤组（班制 / 打卡地点 / 休息日 / 弹性）', 2, NULL, NULL, 'act:att.group', NULL, 0, 1, 0),
    (1129, 1125, '出勤打卡（v26，人人可有）', 2, NULL, NULL, 'act:att.punch', NULL, 0, 1, 0),
    (1130, 1125, '按打卡自动核算月报（只产草稿，不落档）', 2, NULL, NULL, 'act:att.calc', NULL, 0, 1, 0),
    (1131, 1125, '编辑月报（草稿态）', 2, NULL, NULL, 'act:att.edit', NULL, 0, 1, 0),
    (1132, 1125, '发起月报审批流程', 2, NULL, NULL, 'act:att.flow', NULL, 0, 1, 0),
    (1134, 1125, '发起请假申请（v19，人人可有）', 2, NULL, NULL, 'act:leave.apply', NULL, 0, 1, 0),
    (1135, 1125, '审批请假申请（通过即写回假勤明细）', 2, NULL, NULL, 'act:leave.approve', NULL, 0, 1, 0),
    (1136, 1114, '假期管理', 1, 'hrleave', 'M42', 'menu:hrleave', 'clock', 50, 0, 0),
    (1137, 1136, '请假审批 / 假期额度', 1, NULL, NULL, 'page:hrleave', NULL, 0, 1, 0),
    (1138, 1137, '维护假期类型与年度额度（v19）', 2, NULL, NULL, 'act:leave.quota', NULL, 0, 1, 0),
    (1139, 1137, '按司龄自动核算年假额度（v24）', 2, NULL, NULL, 'act:leave.autoquota', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1140, 1114, '排班管理', 1, 'hrshift', 'M49', 'menu:hrshift', 'clock', 60, 0, 0),
    (1141, 1140, '班次字典 / 月度排班表', 1, NULL, NULL, 'page:hrshift', NULL, 0, 1, 0),
    (1142, 1141, '维护班次与月度排班（v23）', 2, NULL, NULL, 'act:shift.edit', NULL, 0, 1, 0),
    (1143, 1114, '招聘管理', 1, 'hrhire', 'M43', 'menu:hrhire', 'target', 70, 0, 0),
    (1144, 1143, '职位 / 候选人 / 招聘分析', 1, NULL, NULL, 'page:hrhire', NULL, 0, 1, 0),
    (1145, 1144, '维护招聘职位与候选人（v22）', 2, NULL, NULL, 'act:hire.edit', NULL, 0, 1, 0),
    (1146, 1144, '候选人转员工档案（分配工号）（v22）', 2, NULL, NULL, 'act:hire.onboard', NULL, 0, 1, 0),
    (1147, 1114, '培训管理', 1, 'hrtrain', 'M50', 'menu:hrtrain', 'folder', 80, 0, 0),
    (1148, 1147, '课程 / 培训班 / 上岗合格 / 讲师 / 培训计划', 1, NULL, NULL, 'page:hrtrain', NULL, 0, 1, 0),
    (1149, 1148, '维护培训课程、培训班、讲师档案与培训计划（v23 / v28）', 2, NULL, NULL, 'act:train.edit', NULL, 0, 1, 0),
    (1150, 1148, '录入参训成绩（v23）', 2, NULL, NULL, 'act:train.score', NULL, 0, 1, 0),
    (1151, 1148, '维护题库与试卷（v29）', 2, NULL, NULL, 'act:exam.edit', NULL, 0, 1, 0),
    (1152, 1148, '阅卷（只改问答题）与查看带答案的答卷（v29）', 2, NULL, NULL, 'act:exam.grade', NULL, 0, 1, 0),
    (1153, 1114, '绩效考核', 1, 'hrperf', 'M51', 'menu:hrperf', 'chart', 90, 0, 0),
    (1154, 1153, '考核周期 / 评分 / 绩效档案', 1, NULL, NULL, 'page:hrperf', NULL, 0, 1, 0),
    (1155, 1154, '维护考核周期与指标模板（v23）', 2, NULL, NULL, 'act:perf.edit', NULL, 0, 1, 0),
    (1156, 1154, '绩效评分与面谈记录（v23）', 2, NULL, NULL, 'act:perf.score', NULL, 0, 1, 0),
    (1157, 1114, '社保公积金', 1, 'hrsi', 'M44', 'menu:hrsi', 'wallet', 100, 0, 0),
    (1158, 1157, '参保名单 / 增减员台账', 1, NULL, NULL, 'page:hrsi', NULL, 0, 1, 0),
    (1159, 1158, '维护参保名单与缴纳基数（v22）', 2, NULL, NULL, 'act:si.edit', NULL, 0, 1, 0),
    (1160, 1158, '维护社保费率方案（v24）', 2, NULL, NULL, 'act:si.policy', NULL, 0, 1, 0),
    (1161, 1114, '规章制度', 1, 'hrdoc', 'M45', 'menu:hrdoc', 'tag', 110, 0, 0),
    (1162, 1161, '制度库 / 已读回执', 1, NULL, NULL, 'page:hrdoc', NULL, 0, 1, 0),
    (1163, 1162, '发布与作废规章制度（v22）', 2, NULL, NULL, 'act:doc.edit', NULL, 0, 1, 0),
    (1164, 1114, '员工服务', 1, 'hrservice', 'M46', 'menu:hrservice', 'id', 120, 0, 0),
    (1165, 1164, '资料变更审核 / 证明开具', 1, NULL, NULL, 'page:hrservice', NULL, 0, 1, 0),
    (1166, 1165, '审核员工资料变更申请（v21）', 2, NULL, NULL, 'act:profile.review', NULL, 0, 1, 0),
    (1167, 1165, '开具在职 / 收入证明（v21）', 2, NULL, NULL, 'act:cert.issue', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1168, 1114, '人事统计', 1, 'hrstat', 'M47', 'menu:hrstat', 'chart', 130, 0, 0),
    (1169, 1168, '人员结构 / 异动分析 / 人力成本', 1, NULL, NULL, 'page:hrstat', NULL, 0, 1, 0),
    (1170, 1114, '企微同步', 1, 'hrwecom', 'M48', 'menu:hrwecom', 'send', 140, 0, 0),
    (1171, 1170, '通讯录差异比对与落库', 1, NULL, NULL, 'page:hrwecom', NULL, 0, 1, 0),
    (1172, 1171, '同步企业微信通讯录（v20）', 2, NULL, NULL, 'act:wecom.sync', NULL, 0, 1, 0),
    (1173, 0, '行政', 0, '', 'G6', 'grp:G6', 'box', 40, 0, 0),
    (1174, 1173, '资源预定', 1, 'adminres', 'M70', 'menu:adminres', 'clock', 10, 0, 0),
    (1175, 1174, '会议室 / 车辆预定', 1, NULL, NULL, 'page:adminres', NULL, 0, 1, 0),
    (1176, 1175, '维护资源（建会议室 / 录车辆）', 2, NULL, NULL, 'act:admin.res', NULL, 0, 1, 0),
    (1177, 1175, '预定资源（人人可有）', 2, NULL, NULL, 'act:admin.book', NULL, 0, 1, 0),
    (1178, 1173, '物资台账', 1, 'adminstock', 'M71', 'menu:adminstock', 'box', 20, 0, 0),
    (1179, 1178, '物品字典 / 出入库流水', 1, NULL, NULL, 'page:adminstock', NULL, 0, 1, 0),
    (1180, 1179, '维护物品与出入库（库存由流水累加，不手改）', 2, NULL, NULL, 'act:admin.stock', NULL, 0, 1, 0),
    (1181, 1173, '用印登记', 1, 'adminseal', 'M72', 'menu:adminseal', 'tag', 30, 0, 0),
    (1182, 1181, '印章字典 / 用印记录', 1, NULL, NULL, 'page:adminseal', NULL, 0, 1, 0),
    (1183, 1182, '维护印章与用印登记', 2, NULL, NULL, 'act:admin.seal', NULL, 0, 1, 0),
    (1184, 1173, '访客登记', 1, 'adminvisit', 'M73', 'menu:adminvisit', 'users', 40, 0, 0),
    (1185, 1184, '来访登记与签离', 1, NULL, NULL, 'page:adminvisit', NULL, 0, 1, 0),
    (1186, 1185, '登记来访 / 签离', 2, NULL, NULL, 'act:admin.visit', NULL, 0, 1, 0),
    (1187, 1173, '固定资产', 1, 'assets', 'M74', 'menu:assets', 'box', 50, 0, 0),
    (1188, 1187, '资产台账 / 按人查看 / 流转记录', 1, NULL, NULL, 'page:assets', NULL, 0, 1, 0),
    (1189, 1188, '资产建档与流转（持有人由流转记录算出，不手改）', 2, NULL, NULL, 'act:asset.edit', NULL, 0, 1, 0),
    (1190, 0, '流程审批', 0, '', 'G5', 'grp:G5', 'flow', 50, 0, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1205, 1190, '审批记录', 1, 'flowrec', 'M61', 'menu:flowrec', 'flow', 60, 0, 0),
    (1206, 1205, '全局流转记录', 1, NULL, NULL, 'page:flowrec', NULL, 0, 1, 0),
    (1207, 0, '组织与配置', 0, '', 'G3', 'grp:G3', 'cog', 60, 0, 0),
    (1208, 1207, '消息中心', 1, 'messages', 'M30', 'menu:messages', 'bell', 10, 0, 0),
    (1209, 1208, '消息列表', 1, NULL, NULL, 'page:messages', NULL, 0, 1, 0),
    (1210, 1209, '发布公告', 2, NULL, NULL, 'act:notice', NULL, 0, 1, 0),
    -- M2 菜单合一: 1211(系统配置)/1212(配置页)/1216(act:workflow)/1217(act:field) 退役, id 不复用;
    --   dict/channel/tag 是活功能点 (SystemController 写闸 dict/channel), 并入 1219 名下
    (1218, 1207, '系统管理', 1, 'sysadmin', 'M32', 'menu:sysadmin', 'id', 30, 0, 0),
    (1219, 1218, '账号 / 角色 / 权限', 1, NULL, NULL, 'page:sysadmin', NULL, 0, 1, 0),
    (1213, 1219, '字典管理', 2, NULL, NULL, 'act:dict', NULL, 0, 1, 0),
    (1214, 1219, '渠道管理', 2, NULL, NULL, 'act:channel', NULL, 0, 1, 0),
    (1215, 1219, '标签管理', 2, NULL, NULL, 'act:tag', NULL, 0, 1, 0),
    (1220, 1219, '系统账号维护', 2, NULL, NULL, 'act:user.manage', NULL, 0, 1, 0),
    (1221, 1219, '角色维护与权限配置', 2, NULL, NULL, 'act:role', NULL, 0, 1, 0),
    (1222, 1219, '菜单树维护（增删改 / 排序 / 层级）', 2, NULL, NULL, 'act:menu.edit', NULL, 0, 1, 0),
    (1223, 1219, '维护企业微信对接凭据（CorpId / Secret / AgentId）', 2, NULL, NULL, 'act:wecom.config', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), GREATEST((SELECT MAX(id) FROM sys_menu), 1223));

-- 批次 8 AB8 (2026-10-17) 追加块: 资产看板两行, 与 V51 迁移同值 (重放幂等; 挂 1173 行政组,
-- 1224 与 1187 menu:assets 平级, 1225 = 看板读点, 台账页签与独立页 /assetboard 同认)。
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1224, 1173, '资产看板', 1, 'assetboard', NULL, 'menu:assetboard', 'chart', 60, 0, 0),
    (1225, 1224, '资产看板读点（台账看板页签与独立页同认）', 2, NULL, NULL, 'act:asset.board', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;

-- 批次 KB2 (2026-10-19) 追加块: 公司资料四行, 与 V62 迁移同值 (重放幂等; 挂 1173 行政组,
-- 1226 与 1224 menu:assetboard 平级 order 70, 1227 页面行, 1228/1229 上传编辑/删任意人两操作点;
-- 功能点先于端点落地, KB4 写端点挂点后生成器才收进 writeAcl)。
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1226, 1173, '规章制度', 1, 'kbfiles', NULL, 'menu:kbfiles', 'folder', 70, 0, 0),
    (1227, 1226, '规章制度页（证照 / 制度 / 合同模板等公司级文件）', 1, NULL, NULL, 'page:kbfile', NULL, 0, 1, 0),
    (1228, 1227, '上传与编辑规章制度文件（含附件补传）', 2, NULL, NULL, 'act:kbfile.upload', NULL, 0, 1, 0),
    (1229, 1227, '删除任意人的规章制度文件', 2, NULL, NULL, 'act:kbfile.deleteAny', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), GREATEST((SELECT MAX(id) FROM sys_menu), 1229));

-- 批次 刀2-固定资产 (2026-10-20) 追加块: 受限「登记修复」权限点一行, 与 V71 迁移同值
-- (重放幂等; 手工流转端点 /api/asset/flow 退役后维修闭环唯一手工入口 = POST /api/asset/repairClose,
-- 挂 act:asset.repairClose)。挂 1188 page:assets 名下照 1189 act:asset.edit 先例 (visible=1 隐藏行);
-- 授权先只 admin(1), 其他角色要不要放收工时拍板 —— 载体 2-12 不动, 三总监载体快照计数不变。
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1230, 1188, '登记修复（维修完成的受限登记入口，维修中才可登记）', 2, NULL, NULL, 'act:asset.repairClose', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), GREATEST((SELECT MAX(id) FROM sys_menu), 1230));

-- 批次 CT5-字典快捷入口 (2026-10-21) 追加块: 受限「字典项新增」权限点一行 (CT4 快捷入口二期 T1,
-- 与 act:dict 管理点分离 —— dict 仍管修改/删除/全量覆写)。树节点 V77 迁移与本 seed 同批双写
-- (运行时只跑 Flyway, 光落 seed 到不了现跑库; 写闸 bases=admin 恒通, 普通角色要用走权限页勾选);
-- 挂 1219 page:sysadmin 名下照 1213
-- act:dict 先例 (visible=1 隐藏行); sys_role_menu 授 admin(1) 留痕轨照 V71 先例; admin 的 can
-- 走 SysadminConstants.ADMIN_EXTRA_CAN 补键 (SysadminDomainTest 钉)。
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1231, 1219, '字典项新增（快捷入口）', 2, NULL, NULL, 'act:dict.add', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), GREATEST((SELECT MAX(id) FROM sys_menu), 1231));

-- 批次 手动分配 (2026-10-22) 追加块: 受限「资产分配」权限点一行, 与 V80 迁移同值 (重放幂等)。
-- 手工流转「分配」方向正规化复活 (2026-10-20 收口拍板「要用再立」兑现): 台账行受限直写入口
-- POST /api/asset/issue, 挂 act:asset.issue。挂 1188 page:assets 名下照 1230 act:asset.repairClose
-- 先例 (visible=1 隐藏行); 授权先只 admin(1), 业务角色零预授权 —— 运行期在权限页手动发放,
-- 载体 2-12 不动, 三总监载体快照计数不变。
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1233, 1188, '资产分配（闲置资产手动领用登记，闲置且不在借才可分配）', 2, NULL, NULL, 'act:asset.issue', NULL, 0, 1, 0)
ON CONFLICT (id) DO UPDATE SET
    parent_id = EXCLUDED.parent_id, name = EXCLUDED.name, menu_type = EXCLUDED.menu_type,
    path = EXCLUDED.path, component = EXCLUDED.component, perms = EXCLUDED.perms,
    icon = EXCLUDED.icon, order_num = EXCLUDED.order_num, visible = EXCLUDED.visible,
    status = EXCLUDED.status;
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), GREATEST((SELECT MAX(id) FROM sys_menu), 1233));

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 1231) ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 手动分配 (2026-10-22) 追加块: act:asset.issue 授 admin(1) —— 与 V80 迁移同值, 重放幂等;
-- can 轨走 SysadminConstants.ADMIN_EXTRA_CAN 补键 (hasPoint 纯 includes, 漏补=前端钮不渲染)。
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1233)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 固资数据权限 (2026-12-17) 追加块: 资产管理员授资产六点粗轨 (menu:assets/
-- page:assets/act:asset.edit/act:asset.issue/act:asset.board/act:asset.repairClose) —— 与 V326
-- 迁移同值 (按 role_key 反查 id, 不硬编码 id 免撞 V106 approval_staff 的 13; 按 perms 反查菜单 id, 重放幂等)。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'assetadmin' AND r.deleted = FALSE
   AND m.perms IN ('menu:assets', 'page:assets', 'act:asset.edit',
                   'act:asset.issue', 'act:asset.board', 'act:asset.repairClose')
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 委托授权 (2026-10-27) 追加块已随团队管理退役收口 (2026-11-04, V212 按-perms 退役):
-- 新装库不再发 menu:team/page:team/act:team.assign 三点与两轨授权; 存量库由 V212 迁移回收。
-- demo 员工吴主管 (SEED-P005) 与账号桥保留 —— 演示数据合法, 与委托授权无耦合。

-- 批次 分公司数据域 (2026-10-27) 追加块: 新树点 act:sysadmin.datascope 一行 (挂 page:sysadmin),
-- 与 V166 迁移同键同值 (NOT EXISTS 免 id 形态, 重放幂等); 授权 admin 追加轨一行。
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '账号数据域配置', 2, NULL, NULL, 'act:sysadmin.datascope', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:sysadmin.datascope');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND m.perms = 'act:sysadmin.datascope'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 定时任务 (2026-11-14 定时任务刀) 追加块: 新树点 act:sysadmin.job 一行 (挂 page:sysadmin),
-- 与 V256 迁移同键同值 (NOT EXISTS 免 id 形态, 重放幂等); 授权 admin 追加轨一行。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '定时任务管理', 2, 'act:sysadmin.job', 195, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:sysadmin.job');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND m.perms = 'act:sysadmin.job'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 企微客户群群发 (2026-12-15 群发 API 刀) 追加块: 新树点 act:wecom.broadcast 一行
-- (挂 page:sysadmin, 照上方 act:sysadmin.job 同形), 与 V296 迁移同键同值 (NOT EXISTS 免 id 形态,
-- 重放幂等)。建群发任务与回查执行结果同点管; admin 走 menus=["*"] 基线恒通不进授权轨 (V294 口径),
-- 业务角色零预授权 —— 专用账号 office-agent 的点运行期在权限页发放。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '企微客户群群发（建群发任务与回查执行结果）', 2, 'act:wecom.broadcast', 196, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:wecom.broadcast');

-- ---------- 4. 角色 base + 点集载体 ----------
-- P1 (2026-10-15): 三总监点集并集快照 —— bdirector(7) ⊆ gm(8), 快照=gm 现档原序;
--     odirector(12) 新建即快照。不做角色继承, 漂移靠权限页人工维护+P3 排查脚本。
-- AB8 (2026-10-17): 7/8/10/12 四角色载体末尾追加 menu:assetboard/act:asset.board 两键 (资产看板,
--     与 V51 迁移同批; odirector 随 gm/bdirector 保「同点集」不变量, 三总监载体仍相等)。
-- KB2 (2026-10-19): 2-12 全部普通角色载体末尾追加 menu:kbfiles 一键 (公司资料菜单可见, 全员可读
--     语义; 与 V62 迁移同批; admin 走 WILDCARD/ADMIN_EXTRA_CAN 不进载体, 载体行 id=1 未动;
--     三总监同 +1 保「同点集」不变量)。KB3 前置修正 (2026-10-19): supplier(4) 的 menu:kbfiles
--     收回 (公司资料内部资料供应商不给, 与 V63 迁移同批), 其余角色不动。
-- 公司资料树 (2026-12-16 公司资料树刀 S3): 10 内部角色载体末尾再追 menu:kbfiletree 一键 (全员可读
--     语义同 kbfiles, supplier(4) 不带; 与 V323 迁移同批; admin 走 WILDCARD/ADMIN_EXTRA_CAN 不进
--     载体快照, 其载体 menu:kbfiletree 由 §17 重放块追加; 三总监同 +1 保「同点集」不变量)。
-- D3① (2026-11-07 从严刀): supplier(4) 摘主站供应商管理入口三点 menu:suppliers/page:suppliers/
--     page:supplier (seed 挂错的内部管理页点, L16 D3: 供应商借此看到全部同行档案; V225 同批,
--     门户自助点全保留, 「我的资料」在门户不吃主站菜单点), 其余角色不动。
INSERT INTO sys_field_data (biz_object, biz_id, data) VALUES
    ('sysadmin.role', 2, '{"base":"business","points":["menu:dashboard","page:dashboard","menu:customers","page:customers","page:customer","act:customer.edit","menu:projects","page:projects","act:project.create","page:project","act:project.price","act:project.stages","act:project.accuracy","act:status.exec","act:status.recon","act:status.invoice","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","act:supplier.edit","act:contract.start","menu:settle","page:settle","act:settle.bizApprove","act:settle.reject","menu:ar","page:ar","act:ar.entry","act:dunning","menu:invoices","page:invoices","menu:finboard","page:finboard","menu:reim","page:reim","act:reim.apply","menu:messages","page:messages","menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:flowrec","page:flowrec","menu:adminres","page:adminres","act:admin.book","menu:adminvisit","page:adminvisit","act:admin.visit","menu:kb","page:kb","menu:contracts","page:contracts","act:contract.edit","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 3, '{"base":"pm","points":["menu:dashboard","page:dashboard","menu:projects","page:projects","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:status.accept","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","menu:settle","page:settle","act:settle.apply","menu:rdproj","page:rdproj","act:rd.nondev.start","menu:reim","page:reim","act:reim.apply","menu:messages","page:messages","menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:flowrec","page:flowrec","menu:adminres","page:adminres","act:admin.book","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 4, '{"base":"supplier","points":["menu:dashboard","page:dashboard","menu:projects","page:projects","page:project","act:supplier.selfEdit","act:contract.supConfirm","menu:settle","page:settle","act:settle.confirm","act:settle.reject","act:bill.gen","act:bill.upload","menu:messages","page:messages","menu:flowrec","page:flowrec"]}'::jsonb),
    ('sysadmin.role', 5, '{"base":"finance","points":["menu:dashboard","page:dashboard","menu:projects","page:projects","page:project","act:status.invoice","act:status.paid","menu:suppliers","page:suppliers","page:supplier","menu:settle","page:settle","act:settle.finApprove","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.confirm","act:bill.note","menu:ar","page:ar","act:ar.invoice","act:ar.receipt","menu:ap","page:ap","act:ap.pay","menu:bank","page:bank","act:bank.pull","act:bank.classify","act:bank.rule","act:bank.import","act:flow.match","menu:cost","page:cost","act:cost.edit","menu:invoices","page:invoices","menu:finboard","page:finboard","menu:reim","page:reim","act:reim.apply","act:reim.finance","act:reim.pay","menu:exptree","page:exptree","act:exp.tree","act:exp.map","menu:coacct","page:coacct","act:coacct.edit","menu:payroll","page:payroll","act:salary.edit","act:salary.import","act:salary.send","act:salary.pay","menu:attend","page:attend","menu:rdproj","page:rdproj","menu:messages","page:messages","act:leave.apply","menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:flowrec","page:flowrec","act:att.punch","act:salary.adjust","act:pay.grade","act:pay.item","menu:adminres","page:adminres","act:admin.book","menu:kb","page:kb","menu:contracts","page:contracts","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 1, '{"base":"admin","points":["menu:dashboard","page:dashboard","menu:customers","page:customers","page:customer","act:customer.edit","menu:projects","page:projects","act:project.create","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:project.accuracy","act:status.exec","act:status.accept","act:status.recon","act:status.invoice","act:status.paid","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","act:supplier.edit","act:supplier.selfEdit","act:contract.start","act:contract.supConfirm","act:contract.hrConfirm","menu:settle","page:settle","act:settle.apply","act:settle.bizApprove","act:settle.confirm","act:settle.approve","act:settle.finApprove","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.upload","act:bill.confirm","act:bill.note","menu:ar","page:ar","act:ar.entry","act:ar.invoice","act:ar.receipt","act:dunning","menu:ap","page:ap","act:ap.pay","menu:bank","page:bank","act:bank.pull","act:bank.classify","act:bank.rule","act:bank.import","act:flow.match","menu:cost","page:cost","act:cost.edit","menu:invoices","page:invoices","menu:reim","page:reim","act:reim.apply","act:reim.finance","act:reim.gm","act:reim.pay","menu:exptree","page:exptree","act:exp.tree","act:exp.map","menu:coacct","page:coacct","act:coacct.edit","menu:payroll","page:payroll","act:salary.edit","act:salary.import","act:salary.send","act:payslip.approve","act:salary.pay","menu:attend","page:attend","act:att.rule","act:att.import","act:att.edit","act:att.flow","menu:rdproj","page:rdproj","act:rd.proj","act:rd.staff","act:rd.nondev.start","act:rd.nondev.approve","menu:finboard","page:finboard","menu:messages","page:messages","act:notice","act:dict","act:channel","act:tag","menu:sysadmin","page:sysadmin","act:user.manage","act:role","act:menu.edit","menu:hr","page:hr","act:hr.edit","act:hr.change","act:hr.post","act:leave.quota","act:leave.apply","act:leave.approve","act:wecom.sync","act:wecom.config","menu:mine","page:mine","act:profile.apply","act:cert.apply","act:profile.review","act:cert.issue","menu:hrtodo","page:hrtodo","menu:hrorg","page:hrorg","menu:hrleave","page:hrleave","menu:hrhire","page:hrhire","act:hire.edit","act:hire.onboard","menu:hrsi","page:hrsi","act:si.edit","menu:hrdoc","page:hrdoc","act:doc.edit","menu:hrservice","page:hrservice","menu:hrstat","page:hrstat","menu:hrwecom","page:hrwecom","menu:hrshift","page:hrshift","act:shift.edit","menu:hrtrain","page:hrtrain","act:train.edit","act:train.score","menu:hrperf","page:hrperf","act:perf.edit","act:perf.score","act:leave.autoquota","act:si.policy","menu:flowrec","page:flowrec","act:att.group","act:att.punch","act:att.calc","act:salary.adjust","act:pay.grade","act:pay.item","menu:adminres","page:adminres","act:admin.res","act:admin.book","menu:adminstock","page:adminstock","act:admin.stock","menu:adminseal","page:adminseal","act:admin.seal","menu:adminvisit","page:adminvisit","act:admin.visit","act:exam.edit","act:exam.grade","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:assets","page:assets","act:asset.edit","menu:contracts","page:contracts","act:contract.edit","report.settle.view","report.settle.recalc","report.settle.confirm","report.settle.adjust"]}'::jsonb),
    ('sysadmin.role', 6, '{"base":"pdirector","points":["menu:dashboard","page:dashboard","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","menu:settle","page:settle","menu:finboard","page:finboard","menu:rdproj","page:rdproj","act:rd.proj","act:rd.staff","act:rd.nondev.approve","menu:reim","page:reim","act:reim.apply","menu:messages","page:messages","menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:flowrec","page:flowrec","menu:adminres","page:adminres","act:admin.book","menu:kb","page:kb","act:kb.edit","act:kb.answer","act:supplier.edit","act:supplier.selfEdit","act:contract.start","act:contract.supConfirm","act:contract.hrConfirm","page:projects","act:project.create","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:project.accuracy","act:status.exec","act:status.accept","act:status.recon","act:status.invoice","act:status.paid","menu:projects","page:customers","page:customer","act:customer.edit","menu:customers","page:contracts","act:contract.edit","menu:contracts","act:settle.apply","act:settle.bizApprove","act:settle.confirm","act:settle.approve","act:settle.finApprove","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.upload","act:bill.confirm","act:bill.note","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 7, '{"base":"bdirector","points":["menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:dashboard","page:dashboard","menu:customers","page:customers","page:customer","act:customer.edit","menu:contracts","page:contracts","act:contract.edit","menu:projects","page:projects","act:project.create","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:project.accuracy","act:status.exec","act:status.accept","act:status.recon","act:status.invoice","act:status.paid","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","act:supplier.edit","act:supplier.selfEdit","act:contract.start","act:contract.supConfirm","act:contract.hrConfirm","menu:settle","page:settle","act:settle.apply","act:settle.bizApprove","act:settle.confirm","act:settle.approve","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.upload","act:bill.confirm","act:bill.note","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:ar","page:ar","act:ar.entry","act:ar.invoice","act:ar.receipt","act:dunning","menu:ap","page:ap","act:ap.pay","menu:bank","page:bank","act:bank.pull","act:bank.classify","act:bank.rule","act:bank.import","act:flow.match","menu:cost","page:cost","act:cost.edit","menu:invoices","page:invoices","menu:finboard","page:finboard","menu:reim","page:reim","act:reim.apply","act:reim.finance","act:reim.gm","act:reim.pay","menu:exptree","page:exptree","act:exp.tree","act:exp.map","menu:coacct","page:coacct","act:coacct.edit","menu:payroll","page:payroll","act:salary.edit","act:salary.import","act:salary.send","act:payslip.approve","act:salary.pay","act:pay.grade","act:salary.adjust","act:pay.item","menu:rdproj","page:rdproj","act:rd.proj","act:rd.staff","act:rd.nondev.start","act:rd.nondev.approve","act:rd.close","menu:hrtodo","page:hrtodo","menu:hr","page:hr","act:hr.edit","act:hr.change","menu:hrorg","page:hrorg","act:hr.post","menu:attend","page:attend","act:att.rule","act:att.import","act:att.group","act:att.punch","act:att.calc","act:att.edit","act:att.flow","act:leave.apply","act:leave.approve","menu:hrleave","page:hrleave","act:leave.quota","act:leave.autoquota","menu:hrshift","page:hrshift","act:shift.edit","menu:hrhire","page:hrhire","act:hire.edit","act:hire.onboard","menu:hrtrain","page:hrtrain","act:train.edit","act:train.score","act:exam.edit","act:exam.grade","menu:hrperf","page:hrperf","act:perf.edit","act:perf.score","menu:hrsi","page:hrsi","act:si.edit","act:si.policy","menu:hrdoc","page:hrdoc","act:doc.edit","menu:hrservice","page:hrservice","act:profile.review","act:cert.issue","menu:hrstat","page:hrstat","menu:hrwecom","page:hrwecom","act:wecom.sync","menu:adminres","page:adminres","act:admin.res","act:admin.book","menu:adminstock","page:adminstock","act:admin.stock","menu:adminseal","page:adminseal","act:admin.seal","menu:adminvisit","page:adminvisit","act:admin.visit","menu:assets","page:assets","act:asset.edit","menu:flowrec","page:flowrec","menu:messages","page:messages","act:notice","act:dict","act:channel","act:tag","menu:sysadmin","page:sysadmin","act:menu.edit","act:wecom.config","menu:assetboard","act:asset.board","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 8, '{"base":"gm","points":["menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:dashboard","page:dashboard","menu:customers","page:customers","page:customer","act:customer.edit","menu:contracts","page:contracts","act:contract.edit","menu:projects","page:projects","act:project.create","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:project.accuracy","act:status.exec","act:status.accept","act:status.recon","act:status.invoice","act:status.paid","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","act:supplier.edit","act:supplier.selfEdit","act:contract.start","act:contract.supConfirm","act:contract.hrConfirm","menu:settle","page:settle","act:settle.apply","act:settle.bizApprove","act:settle.confirm","act:settle.approve","act:settle.finApprove","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.upload","act:bill.confirm","act:bill.note","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:ar","page:ar","act:ar.entry","act:ar.invoice","act:ar.receipt","act:dunning","menu:ap","page:ap","act:ap.pay","menu:bank","page:bank","act:bank.pull","act:bank.classify","act:bank.rule","act:bank.import","act:flow.match","menu:cost","page:cost","act:cost.edit","menu:invoices","page:invoices","menu:finboard","page:finboard","menu:reim","page:reim","act:reim.apply","act:reim.finance","act:reim.gm","act:reim.pay","menu:exptree","page:exptree","act:exp.tree","act:exp.map","menu:coacct","page:coacct","act:coacct.edit","menu:payroll","page:payroll","act:salary.edit","act:salary.import","act:salary.send","act:payslip.approve","act:salary.pay","act:pay.grade","act:salary.adjust","act:pay.item","menu:rdproj","page:rdproj","act:rd.proj","act:rd.staff","act:rd.nondev.start","act:rd.nondev.approve","act:rd.close","menu:hrtodo","page:hrtodo","menu:hr","page:hr","act:hr.edit","act:hr.change","menu:hrorg","page:hrorg","act:hr.post","menu:attend","page:attend","act:att.rule","act:att.import","act:att.group","act:att.punch","act:att.calc","act:att.edit","act:att.flow","act:leave.apply","act:leave.approve","menu:hrleave","page:hrleave","act:leave.quota","act:leave.autoquota","menu:hrshift","page:hrshift","act:shift.edit","menu:hrhire","page:hrhire","act:hire.edit","act:hire.onboard","menu:hrtrain","page:hrtrain","act:train.edit","act:train.score","act:exam.edit","act:exam.grade","menu:hrperf","page:hrperf","act:perf.edit","act:perf.score","menu:hrsi","page:hrsi","act:si.edit","act:si.policy","menu:hrdoc","page:hrdoc","act:doc.edit","menu:hrservice","page:hrservice","act:profile.review","act:cert.issue","menu:hrstat","page:hrstat","menu:hrwecom","page:hrwecom","act:wecom.sync","menu:adminres","page:adminres","act:admin.res","act:admin.book","menu:adminstock","page:adminstock","act:admin.stock","menu:adminseal","page:adminseal","act:admin.seal","menu:adminvisit","page:adminvisit","act:admin.visit","menu:assets","page:assets","act:asset.edit","menu:flowrec","page:flowrec","menu:messages","page:messages","act:notice","act:dict","act:channel","act:tag","menu:sysadmin","page:sysadmin","act:menu.edit","act:wecom.config","menu:assetboard","act:asset.board","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 12, '{"base":"odirector","points":["menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:dashboard","page:dashboard","menu:customers","page:customers","page:customer","act:customer.edit","menu:contracts","page:contracts","act:contract.edit","menu:projects","page:projects","act:project.create","page:project","act:project.price","act:project.party","act:project.qty","act:project.daily","act:project.stages","act:project.accuracy","act:status.exec","act:status.accept","act:status.recon","act:status.invoice","act:status.paid","menu:board","page:board","menu:boardfin","page:boardfin","menu:suppliers","page:suppliers","page:supplier","act:supplier.edit","act:supplier.selfEdit","act:contract.start","act:contract.supConfirm","act:contract.hrConfirm","menu:settle","page:settle","act:settle.apply","act:settle.bizApprove","act:settle.confirm","act:settle.approve","act:settle.finApprove","act:settle.reject","act:settle.pay","act:settle.urge","act:bill.upload","act:bill.confirm","act:bill.note","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:ar","page:ar","act:ar.entry","act:ar.invoice","act:ar.receipt","act:dunning","menu:ap","page:ap","act:ap.pay","menu:bank","page:bank","act:bank.pull","act:bank.classify","act:bank.rule","act:bank.import","act:flow.match","menu:cost","page:cost","act:cost.edit","menu:invoices","page:invoices","menu:finboard","page:finboard","menu:reim","page:reim","act:reim.apply","act:reim.finance","act:reim.gm","act:reim.pay","menu:exptree","page:exptree","act:exp.tree","act:exp.map","menu:coacct","page:coacct","act:coacct.edit","menu:payroll","page:payroll","act:salary.edit","act:salary.import","act:salary.send","act:payslip.approve","act:salary.pay","act:pay.grade","act:salary.adjust","act:pay.item","menu:rdproj","page:rdproj","act:rd.proj","act:rd.staff","act:rd.nondev.start","act:rd.nondev.approve","act:rd.close","menu:hrtodo","page:hrtodo","menu:hr","page:hr","act:hr.edit","act:hr.change","menu:hrorg","page:hrorg","act:hr.post","menu:attend","page:attend","act:att.rule","act:att.import","act:att.group","act:att.punch","act:att.calc","act:att.edit","act:att.flow","act:leave.apply","act:leave.approve","menu:hrleave","page:hrleave","act:leave.quota","act:leave.autoquota","menu:hrshift","page:hrshift","act:shift.edit","menu:hrhire","page:hrhire","act:hire.edit","act:hire.onboard","menu:hrtrain","page:hrtrain","act:train.edit","act:train.score","act:exam.edit","act:exam.grade","menu:hrperf","page:hrperf","act:perf.edit","act:perf.score","menu:hrsi","page:hrsi","act:si.edit","act:si.policy","menu:hrdoc","page:hrdoc","act:doc.edit","menu:hrservice","page:hrservice","act:profile.review","act:cert.issue","menu:hrstat","page:hrstat","menu:hrwecom","page:hrwecom","act:wecom.sync","menu:adminres","page:adminres","act:admin.res","act:admin.book","menu:adminstock","page:adminstock","act:admin.stock","menu:adminseal","page:adminseal","act:admin.seal","menu:adminvisit","page:adminvisit","act:admin.visit","menu:assets","page:assets","act:asset.edit","menu:flowrec","page:flowrec","menu:messages","page:messages","act:notice","act:dict","act:channel","act:tag","menu:sysadmin","page:sysadmin","act:menu.edit","act:wecom.config","menu:assetboard","act:asset.board","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 10, '{"base":"hr","points":["menu:dashboard","page:dashboard","menu:suppliers","page:suppliers","page:supplier","act:contract.hrConfirm","menu:attend","page:attend","act:att.rule","act:att.import","act:att.edit","act:att.flow","menu:reim","page:reim","act:reim.apply","menu:messages","page:messages","menu:hr","page:hr","act:hr.edit","act:hr.change","act:hr.post","act:leave.quota","act:leave.apply","act:leave.approve","act:wecom.sync","menu:mine","page:mine","act:profile.apply","act:cert.apply","act:profile.review","act:cert.issue","menu:hrtodo","page:hrtodo","menu:hrorg","page:hrorg","menu:hrleave","page:hrleave","menu:hrhire","page:hrhire","act:hire.edit","act:hire.onboard","menu:hrsi","page:hrsi","act:si.edit","menu:hrdoc","page:hrdoc","act:doc.edit","menu:hrservice","page:hrservice","menu:hrstat","page:hrstat","menu:hrwecom","page:hrwecom","menu:hrshift","page:hrshift","act:shift.edit","menu:hrtrain","page:hrtrain","act:train.edit","act:train.score","menu:hrperf","page:hrperf","act:perf.edit","act:perf.score","act:leave.autoquota","act:si.policy","menu:flowrec","page:flowrec","act:att.group","act:att.punch","act:att.calc","menu:adminres","page:adminres","act:admin.res","act:admin.book","menu:adminstock","page:adminstock","act:admin.stock","menu:adminseal","page:adminseal","act:admin.seal","menu:adminvisit","page:adminvisit","act:admin.visit","act:exam.edit","act:exam.grade","menu:kb","page:kb","act:kb.edit","act:kb.answer","menu:assets","page:assets","act:asset.edit","menu:assetboard","act:asset.board","report.settle.view","report.settle.recalc","report.settle.confirm","report.settle.adjust","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 9, '{"base":"employee","points":["menu:dashboard","page:dashboard","menu:payroll","page:payroll","act:payslip.approve","menu:attend","page:attend","menu:reim","page:reim","act:reim.apply","menu:messages","page:messages","act:leave.apply","menu:mine","page:mine","act:profile.apply","act:cert.apply","menu:flowrec","page:flowrec","act:att.punch","menu:adminres","page:adminres","act:admin.book","menu:kb","page:kb","menu:kbfiles","menu:kbfiletree"]}'::jsonb),
    ('sysadmin.role', 11, '{"base":"employee","points":["menu:projects","page:projects","page:project","menu:kbfiles","menu:kbfiletree"]}'::jsonb)
ON CONFLICT (biz_object, biz_id) DO UPDATE SET data = EXCLUDED.data, deleted = FALSE;

-- 资产管理员载体行 (固资数据权限刀 2026-12-17): 按 role_key 反查 id (不硬编码 id, V106/V326 序列动态),
-- 幂等 upsert —— 与 V326 载体同值 (6 资产点 base=employee)。
INSERT INTO sys_field_data (biz_object, biz_id, data)
SELECT 'sysadmin.role', r.id,
       '{"base":"employee","points":["menu:assets","page:assets","act:asset.edit","act:asset.issue","act:asset.board","act:asset.repairClose"]}'::jsonb
  FROM sys_role r
 WHERE r.role_key = 'assetadmin' AND r.deleted = FALSE
ON CONFLICT (biz_object, biz_id) DO UPDATE SET data = EXCLUDED.data, deleted = FALSE;

-- ---------- 5. sys_role_menu 追加式授权 ----------
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (2, 1005),
    (2, 1006),
    (2, 1007),
    (2, 1008),
    (2, 1009),
    (2, 1010),
    (2, 1014),
    (2, 1015),
    (2, 1016),
    (2, 1017),
    (2, 1018),
    (2, 1022),
    (2, 1023),
    (2, 1024),
    (2, 1026),
    (2, 1027),
    (2, 1029),
    (2, 1030),
    (2, 1031),
    (2, 1032),
    (2, 1033),
    (2, 1034),
    (2, 1035),
    (2, 1036),
    (2, 1038),
    (2, 1041),
    (2, 1042),
    (2, 1044),
    (2, 1048),
    (2, 1061),
    (2, 1062),
    (2, 1063),
    (2, 1066),
    (2, 1080),
    (2, 1081),
    (2, 1082),
    (2, 1083),
    (2, 1084),
    (2, 1085),
    (2, 1086),
    (2, 1208),
    (2, 1209),
    (2, 1001),
    (2, 1002),
    (2, 1003),
    (2, 1004),
    (2, 1191),
    (2, 1192),
    (2, 1205),
    (2, 1206),
    (2, 1193),
    (2, 1194),
    (2, 1195),
    (2, 1202),
    (2, 1203),
    (2, 1197),
    (2, 1198),
    (2, 1174),
    (2, 1175),
    (2, 1177),
    (2, 1184)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (2, 1185),
    (2, 1186),
    (2, 1056),
    (2, 1057),
    (2, 1011),
    (2, 1012),
    (2, 1013),
    (3, 1005),
    (3, 1006),
    (3, 1014),
    (3, 1015),
    (3, 1017),
    (3, 1019),
    (3, 1020),
    (3, 1021),
    (3, 1022),
    (3, 1025),
    (3, 1029),
    (3, 1030),
    (3, 1031),
    (3, 1032),
    (3, 1033),
    (3, 1034),
    (3, 1035),
    (3, 1041),
    (3, 1042),
    (3, 1043),
    (3, 1107),
    (3, 1108),
    (3, 1111),
    (3, 1084),
    (3, 1085),
    (3, 1086),
    (3, 1208),
    (3, 1209),
    (3, 1001),
    (3, 1002),
    (3, 1003),
    (3, 1004),
    (3, 1191),
    (3, 1192),
    (3, 1205),
    (3, 1206),
    (3, 1193),
    (3, 1194),
    (3, 1195),
    (3, 1202),
    (3, 1203),
    (3, 1197),
    (3, 1198),
    (3, 1174),
    (3, 1175),
    (3, 1177),
    (3, 1056),
    (3, 1057),
    (3, 1058),
    (3, 1059),
    (4, 1005),
    (4, 1006),
    (4, 1014)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (4, 1015),
    (4, 1017),
    (4, 1033),
    (4, 1034),
    (4, 1035),
    (4, 1037),
    (4, 1039),
    (4, 1041),
    (4, 1042),
    (4, 1045),
    (4, 1048),
    (4, 1052),
    (4, 1053),
    (4, 1208),
    (4, 1209),
    (4, 1191),
    (4, 1192),
    (4, 1205),
    (4, 1206),
    (4, 1193),
    (4, 1194),
    (4, 1202),
    (4, 1203),
    (4, 1197),
    (4, 1198),
    (5, 1005),
    (5, 1006),
    (5, 1014),
    (5, 1015),
    (5, 1017),
    (5, 1027),
    (5, 1028),
    (5, 1033),
    (5, 1034),
    (5, 1035),
    (5, 1041),
    (5, 1042),
    (5, 1047),
    (5, 1048),
    (5, 1049),
    (5, 1050),
    (5, 1051),
    (5, 1054),
    (5, 1055),
    (5, 1061),
    (5, 1062),
    (5, 1064),
    (5, 1065),
    (5, 1067),
    (5, 1068),
    (5, 1069),
    (5, 1070),
    (5, 1071),
    (5, 1072),
    (5, 1073),
    (5, 1074),
    (5, 1075),
    (5, 1076),
    (5, 1077),
    (5, 1078),
    (5, 1079)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (5, 1080),
    (5, 1081),
    (5, 1082),
    (5, 1083),
    (5, 1084),
    (5, 1085),
    (5, 1086),
    (5, 1087),
    (5, 1089),
    (5, 1090),
    (5, 1091),
    (5, 1092),
    (5, 1093),
    (5, 1094),
    (5, 1095),
    (5, 1096),
    (5, 1097),
    (5, 1098),
    (5, 1099),
    (5, 1100),
    (5, 1101),
    (5, 1103),
    (5, 1124),
    (5, 1125),
    (5, 1107),
    (5, 1108),
    (5, 1208),
    (5, 1209),
    (5, 1134),
    (5, 1001),
    (5, 1002),
    (5, 1003),
    (5, 1004),
    (5, 1191),
    (5, 1192),
    (5, 1205),
    (5, 1206),
    (5, 1193),
    (5, 1194),
    (5, 1195),
    (5, 1202),
    (5, 1203),
    (5, 1197),
    (5, 1198),
    (5, 1129),
    (5, 1105),
    (5, 1104),
    (5, 1106),
    (5, 1174),
    (5, 1175),
    (5, 1177),
    (5, 1056),
    (5, 1057),
    (5, 1011),
    (5, 1012),
    (1, 1005),
    (1, 1006),
    (1, 1007),
    (1, 1008)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1009),
    (1, 1010),
    (1, 1014),
    (1, 1015),
    (1, 1016),
    (1, 1017),
    (1, 1018),
    (1, 1019),
    (1, 1020),
    (1, 1021),
    (1, 1022),
    (1, 1023),
    (1, 1024),
    (1, 1025),
    (1, 1026),
    (1, 1027),
    (1, 1028),
    (1, 1029),
    (1, 1030),
    (1, 1031),
    (1, 1032),
    (1, 1033),
    (1, 1034),
    (1, 1035),
    (1, 1036),
    (1, 1037),
    (1, 1038),
    (1, 1039),
    (1, 1040),
    (1, 1041),
    (1, 1042),
    (1, 1043),
    (1, 1044),
    (1, 1045),
    (1, 1046),
    (1, 1047),
    (1, 1048),
    (1, 1049),
    (1, 1050),
    (1, 1051),
    (1, 1052),
    (1, 1053),
    (1, 1054),
    (1, 1055),
    (1, 1061),
    (1, 1062),
    (1, 1063),
    (1, 1064),
    (1, 1065),
    (1, 1066),
    (1, 1067),
    (1, 1068),
    (1, 1069),
    (1, 1070),
    (1, 1071),
    (1, 1072),
    (1, 1073),
    (1, 1074),
    (1, 1075),
    (1, 1076)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1077),
    (1, 1078),
    (1, 1079),
    (1, 1080),
    (1, 1081),
    (1, 1084),
    (1, 1085),
    (1, 1086),
    (1, 1087),
    (1, 1088),
    (1, 1089),
    (1, 1090),
    (1, 1091),
    (1, 1092),
    (1, 1093),
    (1, 1094),
    (1, 1095),
    (1, 1096),
    (1, 1097),
    (1, 1098),
    (1, 1099),
    (1, 1100),
    (1, 1101),
    (1, 1102),
    (1, 1103),
    (1, 1124),
    (1, 1125),
    (1, 1126),
    (1, 1127),
    (1, 1131),
    (1, 1132),
    (1, 1107),
    (1, 1108),
    (1, 1109),
    (1, 1110),
    (1, 1111),
    (1, 1112),
    (1, 1082),
    (1, 1083),
    (1, 1208),
    (1, 1209),
    (1, 1210),
    (1, 1213),
    (1, 1214),
    (1, 1215),
    (1, 1218),
    (1, 1219),
    (1, 1220),
    (1, 1221),
    (1, 1222),
    (1, 1117),
    (1, 1118),
    (1, 1119),
    (1, 1120),
    (1, 1123)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1138),
    (1, 1134),
    (1, 1135),
    (1, 1172),
    (1, 1223),
    (1, 1001),
    (1, 1002),
    (1, 1003),
    (1, 1004),
    (1, 1166),
    (1, 1167),
    (1, 1115),
    (1, 1116),
    (1, 1121),
    (1, 1122),
    (1, 1136),
    (1, 1137),
    (1, 1143),
    (1, 1144),
    (1, 1145),
    (1, 1146),
    (1, 1157),
    (1, 1158),
    (1, 1159),
    (1, 1161),
    (1, 1162),
    (1, 1163),
    (1, 1164),
    (1, 1165),
    (1, 1168),
    (1, 1169),
    (1, 1170),
    (1, 1171),
    (1, 1140),
    (1, 1141),
    (1, 1142),
    (1, 1147),
    (1, 1148),
    (1, 1149),
    (1, 1150),
    (1, 1153),
    (1, 1154),
    (1, 1155),
    (1, 1156),
    (1, 1139),
    (1, 1160),
    (1, 1191),
    (1, 1192),
    (1, 1205),
    (1, 1206),
    (1, 1193),
    (1, 1194),
    (1, 1195),
    (1, 1196),
    (1, 1199),
    (1, 1200),
    (1, 1201),
    (1, 1202),
    (1, 1203),
    (1, 1204)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1197),
    (1, 1198),
    (1, 1128),
    (1, 1129),
    (1, 1130),
    (1, 1105),
    (1, 1104),
    (1, 1106),
    (1, 1174),
    (1, 1175),
    (1, 1176),
    (1, 1177),
    (1, 1178),
    (1, 1179),
    (1, 1180),
    (1, 1181),
    (1, 1182),
    (1, 1183),
    (1, 1184),
    (1, 1185),
    (1, 1186),
    (1, 1151),
    (1, 1152),
    (1, 1056),
    (1, 1057),
    (1, 1058),
    (1, 1059),
    (1, 1187),
    (1, 1188),
    (1, 1189),
    (1, 1011),
    (1, 1012),
    (1, 1013),
    (6, 1005),
    (6, 1006),
    (6, 1029),
    (6, 1030),
    (6, 1031),
    (6, 1032),
    (6, 1033),
    (6, 1034),
    (6, 1035),
    (6, 1041),
    (6, 1042),
    (6, 1082),
    (6, 1083),
    (6, 1107),
    (6, 1108),
    (6, 1109),
    (6, 1110),
    (6, 1112),
    (6, 1084),
    (6, 1085),
    (6, 1086),
    (6, 1208),
    (6, 1209),
    (6, 1001),
    (6, 1002),
    (6, 1003),
    (6, 1004)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (6, 1191),
    (6, 1192),
    (6, 1205),
    (6, 1206),
    (6, 1193),
    (6, 1194),
    (6, 1195),
    (6, 1202),
    (6, 1203),
    (6, 1197),
    (6, 1198),
    (6, 1174),
    (6, 1175),
    (6, 1177),
    (6, 1056),
    (6, 1057),
    (6, 1058),
    (6, 1059),
    (6, 1036),
    (6, 1037),
    (6, 1038),
    (6, 1039),
    (6, 1040),
    (6, 1015),
    (6, 1016),
    (6, 1017),
    (6, 1018),
    (6, 1019),
    (6, 1020),
    (6, 1021),
    (6, 1022),
    (6, 1023),
    (6, 1024),
    (6, 1025),
    (6, 1026),
    (6, 1027),
    (6, 1028),
    (6, 1014),
    (6, 1008),
    (6, 1009),
    (6, 1010),
    (6, 1007),
    (6, 1012),
    (6, 1013),
    (6, 1011),
    (6, 1043),
    (6, 1044),
    (6, 1045),
    (6, 1046),
    (6, 1047),
    (6, 1048),
    (6, 1049),
    (6, 1050),
    (6, 1051),
    (6, 1052),
    (6, 1053),
    (6, 1054),
    (6, 1055),
    (7, 1005),
    (7, 1006)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (7, 1007),
    (7, 1008),
    (7, 1009),
    (7, 1014),
    (7, 1015),
    (7, 1017),
    (7, 1024),
    (7, 1027),
    (7, 1029),
    (7, 1030),
    (7, 1031),
    (7, 1032),
    (7, 1033),
    (7, 1034),
    (7, 1035),
    (7, 1041),
    (7, 1042),
    (7, 1061),
    (7, 1062),
    (7, 1080),
    (7, 1081),
    (7, 1082),
    (7, 1083),
    (7, 1084),
    (7, 1085),
    (7, 1086),
    (7, 1208),
    (7, 1209),
    (7, 1001),
    (7, 1002),
    (7, 1003),
    (7, 1004),
    (7, 1191),
    (7, 1192),
    (7, 1205),
    (7, 1206),
    (7, 1193),
    (7, 1194),
    (7, 1195),
    (7, 1202),
    (7, 1203),
    (7, 1197),
    (7, 1198),
    (7, 1174),
    (7, 1175),
    (7, 1177),
    (7, 1184),
    (7, 1185),
    (7, 1186),
    (7, 1056),
    (7, 1057),
    (7, 1011),
    (7, 1012),
    (7, 1013),
    (7, 1010),
    (7, 1016),
    (7, 1018),
    (7, 1019),
    (7, 1020),
    (7, 1021)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (7, 1022),
    (7, 1023),
    (7, 1025),
    (7, 1026),
    (7, 1028),
    (7, 1036),
    (7, 1037),
    (7, 1038),
    (7, 1039),
    (7, 1040),
    (7, 1043),
    (7, 1044),
    (7, 1045),
    (7, 1046),
    (7, 1047),
    (7, 1048),
    (7, 1049),
    (7, 1050),
    (7, 1051),
    (7, 1052),
    (7, 1053),
    (7, 1054),
    (7, 1055),
    (7, 1058),
    (7, 1059),
    (8, 1001),
    (8, 1002),
    (8, 1003),
    (8, 1004),
    (8, 1005),
    (8, 1006),
    (8, 1007),
    (8, 1008),
    (8, 1009),
    (8, 1010),
    (8, 1011),
    (8, 1012),
    (8, 1013),
    (8, 1014),
    (8, 1015),
    (8, 1016),
    (8, 1017),
    (8, 1018),
    (8, 1019),
    (8, 1020),
    (8, 1021),
    (8, 1022),
    (8, 1023),
    (8, 1024),
    (8, 1025),
    (8, 1026),
    (8, 1027),
    (8, 1028),
    (8, 1029),
    (8, 1030),
    (8, 1031),
    (8, 1032),
    (8, 1033),
    (8, 1034),
    (8, 1035)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (8, 1036),
    (8, 1037),
    (8, 1038),
    (8, 1039),
    (8, 1040),
    (8, 1041),
    (8, 1042),
    (8, 1043),
    (8, 1044),
    (8, 1045),
    (8, 1046),
    (8, 1047),
    (8, 1048),
    (8, 1049),
    (8, 1050),
    (8, 1051),
    (8, 1052),
    (8, 1053),
    (8, 1054),
    (8, 1055),
    (8, 1056),
    (8, 1057),
    (8, 1058),
    (8, 1059),
    (8, 1061),
    (8, 1062),
    (8, 1063),
    (8, 1064),
    (8, 1065),
    (8, 1066),
    (8, 1067),
    (8, 1068),
    (8, 1069),
    (8, 1070),
    (8, 1071),
    (8, 1072),
    (8, 1073),
    (8, 1074),
    (8, 1075),
    (8, 1076),
    (8, 1077),
    (8, 1078),
    (8, 1079),
    (8, 1080),
    (8, 1081),
    (8, 1082),
    (8, 1083),
    (8, 1084),
    (8, 1085),
    (8, 1086),
    (8, 1087),
    (8, 1088),
    (8, 1089),
    (8, 1090),
    (8, 1091),
    (8, 1092),
    (8, 1093),
    (8, 1094),
    (8, 1095),
    (8, 1096)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (8, 1097),
    (8, 1098),
    (8, 1099),
    (8, 1100),
    (8, 1101),
    (8, 1102),
    (8, 1103),
    (8, 1104),
    (8, 1105),
    (8, 1106),
    (8, 1107),
    (8, 1108),
    (8, 1109),
    (8, 1110),
    (8, 1111),
    (8, 1112),
    (8, 1113),
    (8, 1115),
    (8, 1116),
    (8, 1117),
    (8, 1118),
    (8, 1119),
    (8, 1120),
    (8, 1121),
    (8, 1122),
    (8, 1123),
    (8, 1124),
    (8, 1125),
    (8, 1126),
    (8, 1127),
    (8, 1128),
    (8, 1129),
    (8, 1130),
    (8, 1131),
    (8, 1132),
    (8, 1134),
    (8, 1135),
    (8, 1136),
    (8, 1137),
    (8, 1138),
    (8, 1139),
    (8, 1140),
    (8, 1141),
    (8, 1142),
    (8, 1143),
    (8, 1144),
    (8, 1145),
    (8, 1146),
    (8, 1147),
    (8, 1148),
    (8, 1149),
    (8, 1150),
    (8, 1151),
    (8, 1152),
    (8, 1153),
    (8, 1154),
    (8, 1155),
    (8, 1156),
    (8, 1157)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (8, 1158),
    (8, 1159),
    (8, 1160),
    (8, 1161),
    (8, 1162),
    (8, 1163),
    (8, 1164),
    (8, 1165),
    (8, 1166),
    (8, 1167),
    (8, 1168),
    (8, 1169),
    (8, 1170),
    (8, 1171),
    (8, 1172),
    (8, 1174),
    (8, 1175),
    (8, 1176),
    (8, 1177),
    (8, 1178),
    (8, 1179),
    (8, 1180),
    (8, 1181),
    (8, 1182),
    (8, 1183),
    (8, 1184),
    (8, 1185),
    (8, 1186),
    (8, 1187),
    (8, 1188),
    (8, 1189),
    (8, 1191),
    (8, 1192),
    (8, 1193),
    (8, 1194),
    (8, 1195),
    (8, 1196),
    (8, 1197),
    (8, 1198),
    (8, 1199),
    (8, 1200),
    (8, 1201),
    (8, 1202),
    (8, 1203),
    (8, 1204),
    (8, 1205),
    (8, 1206),
    (8, 1208),
    (8, 1209),
    (8, 1210),
    (8, 1213),
    (8, 1214),
    (8, 1215),
    (8, 1218),
    (8, 1219),
    (8, 1220)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (8, 1221),
    (8, 1222),
    (8, 1223),
    (10, 1005),
    (10, 1006),
    (10, 1033),
    (10, 1034),
    (10, 1035),
    (10, 1040),
    (10, 1124),
    (10, 1125),
    (10, 1126),
    (10, 1127),
    (10, 1131),
    (10, 1132),
    (10, 1084),
    (10, 1085),
    (10, 1086),
    (10, 1208),
    (10, 1209),
    (10, 1117),
    (10, 1118),
    (10, 1119),
    (10, 1120),
    (10, 1123),
    (10, 1138),
    (10, 1134),
    (10, 1135),
    (10, 1172),
    (10, 1001),
    (10, 1002),
    (10, 1003),
    (10, 1004),
    (10, 1166),
    (10, 1167),
    (10, 1115),
    (10, 1116),
    (10, 1121),
    (10, 1122),
    (10, 1136),
    (10, 1137),
    (10, 1143),
    (10, 1144),
    (10, 1145),
    (10, 1146),
    (10, 1157),
    (10, 1158),
    (10, 1159),
    (10, 1161),
    (10, 1162),
    (10, 1163),
    (10, 1164),
    (10, 1165),
    (10, 1168),
    (10, 1169),
    (10, 1170),
    (10, 1171),
    (10, 1140),
    (10, 1141),
    (10, 1142)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (10, 1147),
    (10, 1148),
    (10, 1149),
    (10, 1150),
    (10, 1153),
    (10, 1154),
    (10, 1155),
    (10, 1156),
    (10, 1139),
    (10, 1160),
    (10, 1191),
    (10, 1192),
    (10, 1205),
    (10, 1206),
    (10, 1193),
    (10, 1194),
    (10, 1195),
    (10, 1202),
    (10, 1203),
    (10, 1197),
    (10, 1198),
    (10, 1128),
    (10, 1129),
    (10, 1130),
    (10, 1174),
    (10, 1175),
    (10, 1176),
    (10, 1177),
    (10, 1178),
    (10, 1179),
    (10, 1180),
    (10, 1181),
    (10, 1182),
    (10, 1183),
    (10, 1184),
    (10, 1185),
    (10, 1186),
    (10, 1151),
    (10, 1152),
    (10, 1056),
    (10, 1057),
    (10, 1058),
    (10, 1059),
    (10, 1187),
    (10, 1188),
    (10, 1189),
    (9, 1005),
    (9, 1006),
    (9, 1097),
    (9, 1098),
    (9, 1102),
    (9, 1124),
    (9, 1125),
    (9, 1084),
    (9, 1085),
    (9, 1086),
    (9, 1208),
    (9, 1209),
    (9, 1134),
    (9, 1001)
ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (9, 1002),
    (9, 1003),
    (9, 1004),
    (9, 1191),
    (9, 1192),
    (9, 1205),
    (9, 1206),
    (9, 1193),
    (9, 1194),
    (9, 1195),
    (9, 1202),
    (9, 1203),
    (9, 1197),
    (9, 1198),
    (9, 1129),
    (9, 1174),
    (9, 1175),
    (9, 1177),
    (9, 1056),
    (9, 1057),
    (11, 1014),
    (11, 1015),
    (11, 1017)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- P1 三总监并集拉齐 (2026-10-15, oa-src 772818c 同型翻案: 不做角色继承, 粗授权同步取并集;
--       快照=gm(8) 现档, odirector(12) 新建即全量。只增不删, 幂等重放。
--       注意含 V14 menu 222 flow:act (FX6 流转闸): 8/12 借此补齐 7 已有的审批办理粗点)。
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (7, 256),
    (7, 1063),
    (7, 1064),
    (7, 1065),
    (7, 1066),
    (7, 1067),
    (7, 1068),
    (7, 1069),
    (7, 1070),
    (7, 1071),
    (7, 1072),
    (7, 1073),
    (7, 1074),
    (7, 1075),
    (7, 1076),
    (7, 1077),
    (7, 1078),
    (7, 1079),
    (7, 1087),
    (7, 1088),
    (7, 1089),
    (7, 1090),
    (7, 1091),
    (7, 1092),
    (7, 1093),
    (7, 1094),
    (7, 1095),
    (7, 1096),
    (7, 1097),
    (7, 1098),
    (7, 1099),
    (7, 1100),
    (7, 1101),
    (7, 1102),
    (7, 1103),
    (7, 1104),
    (7, 1105),
    (7, 1106),
    (7, 1107),
    (7, 1108),
    (7, 1109),
    (7, 1110),
    (7, 1111),
    (7, 1112),
    (7, 1113),
    (7, 1115),
    (7, 1116),
    (7, 1117),
    (7, 1118),
    (7, 1119),
    (7, 1120),
    (7, 1121),
    (7, 1122),
    (7, 1123),
    (7, 1124),
    (7, 1125),
    (7, 1126),
    (7, 1127),
    (7, 1128),
    (7, 1129),
    (7, 1130),
    (7, 1131),
    (7, 1132),
    (7, 1134),
    (7, 1135),
    (7, 1136),
    (7, 1137),
    (7, 1138),
    (7, 1139),
    (7, 1140),
    (7, 1141),
    (7, 1142),
    (7, 1143),
    (7, 1144),
    (7, 1145),
    (7, 1146),
    (7, 1147),
    (7, 1148),
    (7, 1149),
    (7, 1150),
    (7, 1151),
    (7, 1152),
    (7, 1153),
    (7, 1154),
    (7, 1155),
    (7, 1156),
    (7, 1157),
    (7, 1158),
    (7, 1159),
    (7, 1160),
    (7, 1161),
    (7, 1162),
    (7, 1163),
    (7, 1164),
    (7, 1165),
    (7, 1166),
    (7, 1167),
    (7, 1168),
    (7, 1169),
    (7, 1170),
    (7, 1171),
    (7, 1172),
    (7, 1176),
    (7, 1178),
    (7, 1179),
    (7, 1180),
    (7, 1181),
    (7, 1182),
    (7, 1183),
    (7, 1187),
    (7, 1188),
    (7, 1189),
    (7, 1196),
    (7, 1199),
    (7, 1200),
    (7, 1201),
    (7, 1204),
    (7, 1210),
    (7, 1213),
    (7, 1214),
    (7, 1215),
    (7, 1218),
    (7, 1219),
    (7, 1220),
    (7, 1221),
    (7, 1222),
    (7, 1223),
    (8, 190),
    (8, 191),
    (8, 192),
    (8, 193),
    (8, 210),
    (8, 211),
    (8, 212),
    (8, 213),
    (8, 220),
    (8, 221),
    (8, 222),
    (8, 230),
    (8, 231),
    (8, 232),
    (8, 240),
    (8, 241),
    (8, 242),
    (8, 245),
    (8, 260),
    (8, 270),
    (8, 271),
    (8, 300),
    (12, 190),
    (12, 191),
    (12, 192),
    (12, 193),
    (12, 210),
    (12, 211),
    (12, 212),
    (12, 213),
    (12, 220),
    (12, 221),
    (12, 222),
    (12, 230),
    (12, 231),
    (12, 232),
    (12, 240),
    (12, 241),
    (12, 242),
    (12, 245),
    (12, 247),
    (12, 253),
    (12, 254),
    (12, 256),
    (12, 260),
    (12, 264),
    (12, 270),
    (12, 271),
    (12, 290),
    (12, 292),
    (12, 300),
    (12, 333),
    (12, 342),
    (12, 1001),
    (12, 1002),
    (12, 1003),
    (12, 1004),
    (12, 1005),
    (12, 1006),
    (12, 1007),
    (12, 1008),
    (12, 1009),
    (12, 1010),
    (12, 1011),
    (12, 1012),
    (12, 1013),
    (12, 1014),
    (12, 1015),
    (12, 1016),
    (12, 1017),
    (12, 1018),
    (12, 1019),
    (12, 1020),
    (12, 1021),
    (12, 1022),
    (12, 1023),
    (12, 1024),
    (12, 1025),
    (12, 1026),
    (12, 1027),
    (12, 1028),
    (12, 1029),
    (12, 1030),
    (12, 1031),
    (12, 1032),
    (12, 1033),
    (12, 1034),
    (12, 1035),
    (12, 1036),
    (12, 1037),
    (12, 1038),
    (12, 1039),
    (12, 1040),
    (12, 1041),
    (12, 1042),
    (12, 1043),
    (12, 1044),
    (12, 1045),
    (12, 1046),
    (12, 1047),
    (12, 1048),
    (12, 1049),
    (12, 1050),
    (12, 1051),
    (12, 1052),
    (12, 1053),
    (12, 1054),
    (12, 1055),
    (12, 1056),
    (12, 1057),
    (12, 1058),
    (12, 1059),
    (12, 1061),
    (12, 1062),
    (12, 1063),
    (12, 1064),
    (12, 1065),
    (12, 1066),
    (12, 1067),
    (12, 1068),
    (12, 1069),
    (12, 1070),
    (12, 1071),
    (12, 1072),
    (12, 1073),
    (12, 1074),
    (12, 1075),
    (12, 1076),
    (12, 1077),
    (12, 1078),
    (12, 1079),
    (12, 1080),
    (12, 1081),
    (12, 1082),
    (12, 1083),
    (12, 1084),
    (12, 1085),
    (12, 1086),
    (12, 1087),
    (12, 1088),
    (12, 1089),
    (12, 1090),
    (12, 1091),
    (12, 1092),
    (12, 1093),
    (12, 1094),
    (12, 1095),
    (12, 1096),
    (12, 1097),
    (12, 1098),
    (12, 1099),
    (12, 1100),
    (12, 1101),
    (12, 1102),
    (12, 1103),
    (12, 1104),
    (12, 1105),
    (12, 1106),
    (12, 1107),
    (12, 1108),
    (12, 1109),
    (12, 1110),
    (12, 1111),
    (12, 1112),
    (12, 1113),
    (12, 1115),
    (12, 1116),
    (12, 1117),
    (12, 1118),
    (12, 1119),
    (12, 1120),
    (12, 1121),
    (12, 1122),
    (12, 1123),
    (12, 1124),
    (12, 1125),
    (12, 1126),
    (12, 1127),
    (12, 1128),
    (12, 1129),
    (12, 1130),
    (12, 1131),
    (12, 1132),
    (12, 1134),
    (12, 1135),
    (12, 1136),
    (12, 1137),
    (12, 1138),
    (12, 1139),
    (12, 1140),
    (12, 1141),
    (12, 1142),
    (12, 1143),
    (12, 1144),
    (12, 1145),
    (12, 1146),
    (12, 1147),
    (12, 1148),
    (12, 1149),
    (12, 1150),
    (12, 1151),
    (12, 1152),
    (12, 1153),
    (12, 1154),
    (12, 1155),
    (12, 1156),
    (12, 1157),
    (12, 1158),
    (12, 1159),
    (12, 1160),
    (12, 1161),
    (12, 1162),
    (12, 1163),
    (12, 1164),
    (12, 1165),
    (12, 1166),
    (12, 1167),
    (12, 1168),
    (12, 1169),
    (12, 1170),
    (12, 1171),
    (12, 1172),
    (12, 1174),
    (12, 1175),
    (12, 1176),
    (12, 1177),
    (12, 1178),
    (12, 1179),
    (12, 1180),
    (12, 1181),
    (12, 1182),
    (12, 1183),
    (12, 1184),
    (12, 1185),
    (12, 1186),
    (12, 1187),
    (12, 1188),
    (12, 1189),
    (12, 1191),
    (12, 1192),
    (12, 1193),
    (12, 1194),
    (12, 1195),
    (12, 1196),
    (12, 1197),
    (12, 1198),
    (12, 1199),
    (12, 1200),
    (12, 1201),
    (12, 1202),
    (12, 1203),
    (12, 1204),
    (12, 1205),
    (12, 1206),
    (12, 1208),
    (12, 1209),
    (12, 1210),
    (12, 1213),
    (12, 1214),
    (12, 1215),
    (12, 1218),
    (12, 1219),
    (12, 1220),
    (12, 1221),
    (12, 1222),
    (12, 1223)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 8 AB8 (2026-10-17) 追加块: 资产看板 menu:assetboard/act:asset.board 授 admin(1) + 四预置
-- 角色 gm(8)/bdirector(7)/hr(10)/odirector(12) —— oa-src 同口径 (总经办/运营总监/商务总监/人事);
-- pdirector(6) 不授 (缺资产读键, 见 V51 注); 与 V51 迁移同值, 重放幂等。
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1224), (1, 1225),
    (7, 1224), (7, 1225),
    (8, 1224), (8, 1225),
    (10, 1224), (10, 1225),
    (12, 1224), (12, 1225)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 KB2 (2026-10-19) 追加块: 公司资料 menu:kbfiles 授全部普通角色 2-12 (全员可读语义, 默认勾),
-- admin(1) 四行 (菜单/页面/两操作点) 显式授照 V46/V54 先例形状 (基线恒通, 勾全留痕); page/act 三键
-- 对普通角色不默认授, 要用走权限页勾选。与 V62 迁移同值, 重放幂等。
-- KB3 前置修正 (2026-10-19): supplier(4) 收回 —— 公司资料是内部资料供应商不给 (oa-src 先例),
--   (4, 1226) 一行删除, 与 V63 迁移同值; 其余内部角色 2-3/5-12 保持不动。
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1226), (1, 1227), (1, 1228), (1, 1229),
    (2, 1226), (3, 1226), (5, 1226), (6, 1226),
    (7, 1226), (8, 1226), (9, 1226), (10, 1226), (11, 1226), (12, 1226)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 批次 刀2-固定资产 (2026-10-20) 追加块: act:asset.repairClose 授 admin(1) —— 与 V71 迁移同值,
-- 重放幂等; can 轨走 SysadminConstants.ADMIN_EXTRA_CAN 补键 (hasPoint 纯 includes, 漏补=前端钮不渲染)。
INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1230)
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 6. 34 演示账号 (admin 不在此列) ----------
-- E2 ②: 供应商演示账号编号一律按**本仓 supplier.sql 的档案 id** 归一 (SupplierMapping.account
--   = 's' + %04d(id)), 不再抄原站抓包编号 —— 抓包站有 30 档、本仓 seed 只 12 档, 照抄会让
--   s0025~s0030 指向不存在的档案、门户按账号反查档案必失败。对应关系 (id → 账号 → 档案):
--   3→s0003 贵州言构 / 8→s0008 言构技术公司 / 9→s0009 分手的方式地方333333 /
--   10→s0010 kasim1 / 11→s0011 TEST供应商（手动）/ 12→s0012 [UI测试]邀约侦察供应商;
--   2→s0002 kasim 本就对齐未动。留痕文案里的账号串同步改 (第 7 段载体按 username 反查)。
INSERT INTO sys_user (username, nickname, user_type, email, phone, password, status, must_change_password, pwd_wrong_count, login_at, remark)
VALUES
    ('s0012', '[UI测试]邀约侦察供应商', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-21 07:06+08', '波1 seed 演示账号'),
    ('s0011', 'TEST供应商（手动）', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('kasim', '测试人员1', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-21 03:39+08', '波1 seed 演示账号'),
    ('s0010', 'kasim1', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('s0009', '分手的方式地方333333', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('s0008', '言构技术公司', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('s0003', '贵州言构', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('s0002', 'kasim', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-21 03:43+08', '波1 seed 演示账号'),
    ('demo_pm1', '演示经理甲', 0, NULL, '19900001054', '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('gongyingshang', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_fin1', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_fin2', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_fin3', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('wangtingwei', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_hr1', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('sunli', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_hr2', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_hr3', '', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_pa1', '演示助理甲', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_pa2', '演示助理乙', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('demo_pa3', '演示助理丙', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-18 08:03+08', '波1 seed 演示账号'),
    ('cruz', 'R. Cruz', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-20 02:38+08', '波1 seed 演示账号'),
    ('huangmin', '黄敏', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('sunyi', '孙毅', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('yunbiao', '张云', 1, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-20 10:05+08', '波1 seed 演示账号'),
    ('huyang', '胡杨', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('hehua', '何华', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('wangjianguo', '王建国', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('bizdir', '李强', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('director', '高明', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('zhoumin', '周敏', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-20 03:06+08', '波1 seed 演示账号'),
    ('sunxiao', '孙晓', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('zhaoyifan', '赵一凡', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, NULL, '波1 seed 演示账号'),
    ('linchuan', '林川', 0, NULL, NULL, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0, '2026-09-20 10:05+08', '波1 seed 演示账号')
ON CONFLICT (username) WHERE NOT deleted DO UPDATE SET
    nickname = EXCLUDED.nickname, user_type = EXCLUDED.user_type, phone = EXCLUDED.phone,
    email = EXCLUDED.email, status = EXCLUDED.status, login_at = EXCLUDED.login_at,
    remark = EXCLUDED.remark;

-- ---------- 7. 账号留痕/创建人载体 (按 username 反查 id, 幂等) ----------
INSERT INTO sys_field_data (biz_object, biz_id, data)
SELECT 'sysadmin.account', u.id, v.data FROM (VALUES
    ('s0012', '{"createdBy":"管理员","logs":[{"at":"2026-09-21 14:48","who":"admin","field":"重置密码","from":"******","to":"******"},{"at":"2026-09-21 14:40","who":"管理员","field":"邀请建号","from":"—","to":"s0012 / [UI测试]邀约侦察供应商（初始口令已生成，不入库）"}]}'::jsonb),
    ('s0011', '{"createdBy":"管理员","logs":[{"at":"2026-09-21 13:47","who":"管理员","field":"邀请建号","from":"—","to":"s0011 / TEST供应商（手动）（初始口令已生成，不入库）"}]}'::jsonb),
    ('kasim', '{"createdBy":"admin","logs":[{"at":"2026-09-21 11:30","who":"admin","field":"姓名","from":"演示开发甲","to":"测试人员1"},{"at":"2026-09-21 11:29","who":"admin","field":"创建账号","from":"—","to":"kasim / 演示开发甲 / pm"}]}'::jsonb),
    ('s0010', '{"createdBy":"管理员","logs":[{"at":"2026-09-20 17:36","who":"管理员","field":"邀请建号","from":"—","to":"s0010 / kasim1（初始口令已生成，不入库）"}]}'::jsonb),
    ('s0009', '{"createdBy":"管理员","logs":[{"at":"2026-09-20 17:35","who":"管理员","field":"邀请建号","from":"—","to":"s0009 / 分手的方式地方333333（初始口令已生成，不入库）"}]}'::jsonb),
    ('s0008', '{"createdBy":"管理员","logs":[{"at":"2026-09-20 17:32","who":"管理员","field":"邀请建号","from":"—","to":"s0008 / 言构技术公司（初始口令已生成，不入库）"}]}'::jsonb),
    ('s0003', '{"createdBy":"管理员","logs":[{"at":"2026-09-20 09:02","who":"管理员","field":"邀请建号","from":"—","to":"s0003 / 贵州言构（初始口令已生成，不入库）"}]}'::jsonb),
    ('s0002', '{"createdBy":"管理员","logs":[{"at":"2026-09-20 17:56","who":"admin","field":"重置密码","from":"******","to":"******"},{"at":"2026-09-19 12:00","who":"管理员","field":"邀请建号","from":"—","to":"s0002 / kasim（初始口令已生成，不入库）"}]}'::jsonb),
    ('demo_pm1', '{"createdBy":"admin","logs":[{"at":"2026-09-19 00:40","who":"admin","field":"创建账号","from":"—","to":"demo_pm1 / 演示经理甲 / pm"}]}'::jsonb),
    ('gongyingshang', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_fin1', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_fin2', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_fin3', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('wangtingwei', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_hr1', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('sunli', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_hr2', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb)
) AS v(username, data) JOIN sys_user u ON u.username = v.username AND NOT u.deleted
ON CONFLICT (biz_object, biz_id) DO UPDATE SET data = EXCLUDED.data, deleted = FALSE;

INSERT INTO sys_field_data (biz_object, biz_id, data)
SELECT 'sysadmin.account', u.id, v.data FROM (VALUES
    ('demo_hr3', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_pa1', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_pa2', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('demo_pa3', '{"createdBy":"admin","logs":[{"at":"2026-09-18 08:02","who":"系统恢复","field":"恢复重建","from":"9/18 误导入被清","to":"临时密码，待管理员重置"}]}'::jsonb),
    ('cruz', '{"createdBy":"","logs":[]}'::jsonb),
    ('huangmin', '{"createdBy":"","logs":[]}'::jsonb),
    ('sunyi', '{"createdBy":"","logs":[]}'::jsonb),
    ('yunbiao', '{"createdBy":"","logs":[]}'::jsonb),
    ('huyang', '{"createdBy":"","logs":[]}'::jsonb),
    ('hehua', '{"createdBy":"","logs":[]}'::jsonb),
    ('wangjianguo', '{"createdBy":"","logs":[]}'::jsonb),
    ('bizdir', '{"createdBy":"","logs":[]}'::jsonb),
    ('director', '{"createdBy":"","logs":[]}'::jsonb),
    ('zhoumin', '{"createdBy":"","logs":[]}'::jsonb),
    ('sunxiao', '{"createdBy":"","logs":[]}'::jsonb),
    ('zhaoyifan', '{"createdBy":"","logs":[]}'::jsonb),
    ('linchuan', '{"createdBy":"","logs":[]}'::jsonb)
) AS v(username, data) JOIN sys_user u ON u.username = v.username AND NOT u.deleted
ON CONFLICT (biz_object, biz_id) DO UPDATE SET data = EXCLUDED.data, deleted = FALSE;

-- ---------- 8. 账号-角色绑定 ----------
INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, v.role_id FROM (VALUES
    ('s0012', 4),
    ('s0011', 4),
    ('kasim', 3),
    ('s0010', 4),
    ('s0009', 4),
    ('s0008', 4),
    ('s0003', 4),
    ('s0002', 4),
    ('demo_pm1', 3),
    ('gongyingshang', 2),
    ('demo_fin1', 5),
    ('demo_fin2', 5),
    ('demo_fin3', 5),
    ('wangtingwei', 10),
    ('demo_hr1', 10),
    ('sunli', 10),
    ('demo_hr2', 10),
    ('demo_hr3', 10),
    ('demo_pa1', 11),
    ('demo_pa2', 11),
    ('demo_pa3', 11),
    ('cruz', 4),
    ('huangmin', 4),
    ('sunyi', 4),
    ('yunbiao', 4),
    ('huyang', 9),
    ('hehua', 10),
    ('wangjianguo', 8),
    ('bizdir', 7),
    ('director', 6),
    ('zhoumin', 5),
    ('sunxiao', 3),
    ('zhaoyifan', 3),
    ('linchuan', 2)
) AS v(username, role_id) JOIN sys_user u ON u.username = v.username AND NOT u.deleted
ON CONFLICT (user_id, role_id) DO NOTHING;

-- ---------- 9. 组织数据域演示 (V166/B 刀, governance §12; 生产 Flyway-only 不灌本段) ----------
-- 档位演示: seed_apr01/02 (张三/李四, 技术部) = 仅个人 —— 普通员工只看自己的考勤/工资;
-- 运营总监 qianyunying (员工 SEED-P006, V163 造: 档案挂项目部 + 基地运营部 leader) =
-- 手动清单勾基地运营部 —— 跨片区案例 (六基地全可见, 本部职能面不看)。口令同 demo 串 DevSmoke123。
UPDATE sys_user SET data_scope = 5
 WHERE username IN ('seed_apr01', 'seed_apr02') AND deleted = FALSE;

INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password,
                      pwd_wrong_count, data_scope, remark)
SELECT 'qianyunying', '钱运营', 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi',
       0, FALSE, 0, 2, 'B 刀演示: 运营总监 (数据域=手动清单勾基地运营部)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'qianyunying' AND deleted = FALSE);

UPDATE hros_employee
   SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'qianyunying' AND deleted = FALSE)
 WHERE emp_no = 'SEED-P006' AND deleted = FALSE AND sys_user_id IS NULL;

INSERT INTO sys_user_scope_node (user_id, dept_id)
SELECT u.id, d.id
  FROM sys_user u, hros_department d
 WHERE u.username = 'qianyunying' AND u.deleted = FALSE
   AND d.serial_no = 'SEED-BASEOPS' AND d.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_user_scope_node n
                    WHERE n.user_id = u.id AND n.dept_id = d.id);

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
  FROM sys_user u, sys_role r
 WHERE u.username = 'qianyunying' AND u.deleted = FALSE AND r.role_key = 'employee'
   AND NOT EXISTS (SELECT 1 FROM sys_user_role ur WHERE ur.user_id = u.id AND ur.role_id = r.id);

-- ---------- 9b. e2e 演示账号 (odirector, 2026-11-06 e2e 业务闭环刀) ----------
-- 缺口: 12 业务角色里 odirector 是唯一无演示账号的 (侦察 e2e 刀 §4)。
-- 用途 = e2e L0 角色可见性冒烟 (登录 → 菜单面); 不桥员工档案 (自助页不归它)。
-- 自助三页演示用 seed_apr01 (张三: 挂演示考勤组 + V109 打卡种子, 登录可达 mine 族)。
INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password,
                      pwd_wrong_count, data_scope, remark)
SELECT 'odseed01', '欧盛', 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi',
       0, FALSE, 0, 5, 'e2e 演示: 运营总监 (L0 角色覆盖)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'odseed01' AND deleted = FALSE);

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
  FROM sys_user u, sys_role r
 WHERE u.username = 'odseed01' AND u.deleted = FALSE AND r.role_key = 'odirector'
   AND NOT EXISTS (SELECT 1 FROM sys_user_role ur WHERE ur.user_id = u.id AND ur.role_id = r.id);

-- ---------- 9c. 固资数据权限刀演示账号 (2026-12-16 拍板 Q9; 生产 Flyway-only 不灌本段) ----------
-- 两个 assetadmin 账号覆盖「单部门 / 多部门」两形态 (方案 D 范围挂账号):
--   assetadmin01 = 员工档挂镇江保密区 + 本部门档 (3) → 可见 407 件 (dev oa-dev2 实测);
--   assetadmin02 = 员工档挂总经办 + 手动清单 (2) 勾镇江保密区+常州 → 可见 410 件 (勾兄弟节点非根=多部门非全部)。
-- 口令同 demo 串 DevSmoke123。
INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password,
                      pwd_wrong_count, data_scope, remark)
SELECT 'assetadmin01', '资产管理员·镇江', 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi',
       0, FALSE, 0, 3, '固资数据权限演示: 资产管理员 (镇江保密区, 本部门档)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'assetadmin01' AND deleted = FALSE);

INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password,
                      pwd_wrong_count, data_scope, remark)
SELECT 'assetadmin02', '资产管理员·总经办', 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi',
       0, FALSE, 0, 2, '固资数据权限演示: 资产管理员 (总经办, 手动清单勾镇江保密区+常州)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'assetadmin02' AND deleted = FALSE);

INSERT INTO hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, work_status,
                           created_at, updated_at, deleted)
SELECT 'SEED-AA01', '资产管理员·镇江', 1,
       (SELECT id FROM hros_department WHERE serial_no = 'SEED-ZJK' AND deleted = FALSE),
       (SELECT id FROM sys_user WHERE username = 'assetadmin01' AND deleted = FALSE),
       1, now(), now(), FALSE
 WHERE NOT EXISTS (SELECT 1 FROM hros_employee WHERE emp_no = 'SEED-AA01' AND deleted = FALSE);

INSERT INTO hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, work_status,
                           created_at, updated_at, deleted)
SELECT 'SEED-AA02', '资产管理员·总经办', 0,
       (SELECT id FROM hros_department WHERE serial_no = 'SEED-GM' AND deleted = FALSE),
       (SELECT id FROM sys_user WHERE username = 'assetadmin02' AND deleted = FALSE),
       1, now(), now(), FALSE
 WHERE NOT EXISTS (SELECT 1 FROM hros_employee WHERE emp_no = 'SEED-AA02' AND deleted = FALSE);

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
  FROM sys_user u, sys_role r
 WHERE u.username IN ('assetadmin01', 'assetadmin02') AND u.deleted = FALSE
   AND r.role_key = 'assetadmin' AND r.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_user_role ur WHERE ur.user_id = u.id AND ur.role_id = r.id);

INSERT INTO sys_user_scope_node (user_id, dept_id)
SELECT u.id, d.id
  FROM sys_user u, hros_department d
 WHERE u.username = 'assetadmin02' AND u.deleted = FALSE
   AND d.serial_no IN ('SEED-ZJK', 'SEED-CZ') AND d.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM sys_user_scope_node n WHERE n.user_id = u.id AND n.dept_id = d.id);

-- ---------- 10. 委托授权修刀 (2026-10-30) 追加块: V184 同值四段, 重放幂等 ----------
-- 冒烟 (腾讯测试环境 §14, 计划 docs/归档/任务计划-委托授权修刀-2026-10-30.md) 四断点:
--   A 桥时序 (V161 4c 迁移期跑、wangtingwei 是本文件 §6 批次建的 —— 全新装库迁移先于
--     seed 恒 NULL, 圈人恒空集; 原注释「由 V161 4c 维护, 本文件不重复」作废);
--   B hr ⊉ employee 不变式两半边: 载体缺工资三键 + 若依轨缺 V23/V24/V25 三菜单;
--   C 三总监若依轨漏收 (V161 ③ 只收载体轨): seed 历史块的 1220/1221 授权在, 本块尾删
--     收敛 (同文件早块先插后删, 终态与 V184 一致)。
UPDATE hros_employee
   SET sys_user_id = (SELECT id FROM sys_user WHERE username = 'wangtingwei' AND deleted = FALSE)
 WHERE emp_no = 'SEED-P005' AND deleted = FALSE AND sys_user_id IS NULL;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:payroll", "page:payroll", "act:payslip.approve"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payslip.approve"]'::jsonb;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN ('finance:asset', 'finance:kb', 'project:daily')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

DELETE FROM sys_role_menu rm
 USING sys_role r, sys_menu m
 WHERE rm.role_id = r.id AND rm.menu_id = m.id
   AND r.role_key IN ('bdirector', 'gm', 'odirector') AND r.deleted = FALSE
   AND m.perms IN ('act:role', 'act:user.manage');

-- ---------- 11. 任务中心刀 (2026-10-30) 追加块: V189 同值, 重放幂等 ----------
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 故本块必须排在 §4 之后重放一遍 (与 V189 5a/5b 同 SQL), 新库/老库终态一致。
-- 冒烟见 docs/归档/任务计划-任务中心-2026-10-30.md: 菜单三行 + 全员 menu:task/page:task + admin act:task.manage。
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '任务中心', 1, 'tasks', 'task/index', 'menu:task', 'list', 110, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:task');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '任务中心页', 1, NULL, NULL, 'page:task', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:task'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:task');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '查看全部任务', 2, NULL, NULL, 'act:task.manage', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:task'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:task.manage');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:task', 'page:task', 'act:task.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:task", "page:task"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:task"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:task.manage"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:task.manage"]'::jsonb;

-- ---------- 12. 薪酬与考勤月报授点刀 (2026-11-11) 追加块: V235 同值, 重放幂等 ----------
-- 拍板定稿 (TODO 总板 2026-11-10 登记): finance 授 payroll.* 17 写点, hr 授 attendance.monthly.seal,
-- employee 补自助四件 (my-attendance/confirm.self/my-payslip/slip.self); attendance.monthly.finance
-- 随 V292 整组封账刀退役 (财务落档下线, 封账只留人事一步)。
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 故本块必须排在 §4 之后重放一遍 (与 V235 同 SQL), 新库/老库终态一致。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬归档', 2, 'payroll.archive.edit', 10 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.archive.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪资设置', 2, 'payroll.group.edit', 30 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.group.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬项目', 2, 'payroll.item.edit', 40 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.item.edit');

-- 薪资组成员菜单与 payroll.member.edit 点随 V291 合组刀下线 (成员挂摘归考勤组页面)

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '月度薪资', 2, 'payroll.monthly.edit', 70 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.monthly.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '工资发放批', 2, 'payroll.pay.edit', 80 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.pay.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬报表导出', 2, 'payroll.report.export', 90 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.report.export');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬结算单', 2, 'payroll.settlement.edit', 120 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.settlement.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '工资条批次', 2, 'payroll.slip.edit', 130 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.slip.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '计薪模板', 2, 'payroll.template.edit', 160 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.template.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '考勤月报封账', 2, 'attendance.monthly.seal', 170 FROM sys_menu p
 WHERE p.perms = 'page:attend' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'attendance.monthly.seal');

-- 考勤月报财务落档菜单与 attendance.monthly.finance 点随 V292 整组封账刀下线 (财务落档取消, 封账只留人事一步)

-- 考勤月报增强刀 A: 确认下发按钮点此前只在 permission-policy 走 admin 基线, hr 缺挂 (按钮不出现)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '考勤月报确认下发', 2, 'attendance.monthly.confirm', 190 FROM sys_menu p
 WHERE p.perms = 'page:attend' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'attendance.monthly.confirm');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'finance' AND r.deleted = FALSE
   AND m.perms IN ('payroll.archive.edit', 'payroll.group.edit',
                   'payroll.item.edit',
                   'payroll.monthly.edit', 'payroll.pay.edit', 'payroll.report.export',
                   'payroll.settlement.edit',
                   'payroll.slip.edit', 'payroll.slip.self',
                   'payroll.template.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN ('attendance.monthly.seal', 'attendance.monthly.confirm')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('employee', 'staff') AND r.deleted = FALSE
   AND m.perms IN ('menu:my-attendance', 'attendance.confirm.self', 'menu:my-payslip', 'payroll.slip.self')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["payroll.archive.edit", "payroll.group.edit", "payroll.item.edit", "payroll.monthly.edit", "payroll.pay.edit", "payroll.report.export", "payroll.settlement.edit", "payroll.slip.edit", "payroll.slip.self", "payroll.template.edit"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'finance' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["payroll.archive.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["attendance.monthly.seal"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["attendance.monthly.seal"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["attendance.monthly.confirm"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["attendance.monthly.confirm"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:my-attendance", "attendance.confirm.self", "menu:my-payslip", "payroll.slip.self"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role WHERE role_key IN ('employee', 'staff') AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["payroll.slip.self"]'::jsonb;

-- ---------- 13. 薪酬菜单重组刀 切片3「薪酬页签权限点」追加块: V256 同值 + V294 换点, 重放幂等 ----------
-- 5 个一级签 + 10 个二级签各一个 act 点 (纯前端显隐点, 无读键无写端点 = permission-policy 零格,
-- 同 asset.board 先例); groups 签随合组刀退役, settings 签 (V294 薪资设置入口搬入刀) 只授 finance,
-- 其余现在能看 payroll 的角色 (bdirector/gm/odirector/employee/hr) 各授 14 点, finance 15 点,
-- pa 经父角色 employee 载体继承照旧全可见 (不含 settings), admin 走 menus=["*"] 不进载体。
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 —— 故本块必须排在
-- §4 之后重放一遍 (与 V256/V294 同 SQL), 新库/老库终态一致。树位一律挂 page:payroll (sys_menu 现无
-- act 挂 act 先例); 免 id INSERT..SELECT + NOT EXISTS, 交付库序列已过 1233, 显式 id 会撞行。

-- ---------- 13a. sys_menu 15 行 (menu_type=2 按钮行, 全挂薪酬页 page:payroll 下) ----------
-- 一级签 5 点
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资配置', 2, 'act:payroll.nav.config', 200 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：计薪与发放', 2, 'act:payroll.nav.monthly', 201 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：电子工资条', 2, 'act:payroll.nav.slip', 202 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：报表分析', 2, 'act:payroll.nav.report', 203 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.report');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：操作记录', 2, 'act:payroll.nav.oplog', 204 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.oplog');

-- 二级签 10 点 (薪资配置 4)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资项目', 2, 'act:payroll.nav.config.items', 205 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.items');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：计薪模板', 2, 'act:payroll.nav.config.templates', 206 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.templates');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资设置', 2, 'act:payroll.nav.config.settings', 207 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.settings');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：薪资档案', 2, 'act:payroll.nav.config.archives', 208 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.config.archives');

-- 二级签 (计薪与发放 3)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：月度计薪单', 2, 'act:payroll.nav.monthly.monthly', 210 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.monthly');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：工资发放', 2, 'act:payroll.nav.monthly.pay', 211 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.pay');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：离职结算', 2, 'act:payroll.nav.monthly.settlements', 212 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.monthly.settlements');

-- 二级签 (电子工资条 3)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：发放记录', 2, 'act:payroll.nav.slip.batches', 213 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.batches');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：反馈记录', 2, 'act:payroll.nav.slip.feedbacks', 214 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.feedbacks');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬页签：发放统计', 2, 'act:payroll.nav.slip.stats', 215 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payroll.nav.slip.stats');

-- ---------- 13b. sys_role_menu 若依 perms 轨 (粗粒度授权索引, 只增不删; 授「现在能看薪酬」的角色) ----------
-- employee/staff 双键兼容 (V4 建名 staff / seed 改名 employee, V235 同口径); pa 不在此列 ——
-- 其可见性来自父角色 employee 载体继承, 载体追加自动随继承生效。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('finance', 'bdirector', 'gm', 'odirector', 'employee', 'staff', 'hr')
   AND r.deleted = FALSE
   AND m.perms IN ('act:payroll.nav.config', 'act:payroll.nav.monthly', 'act:payroll.nav.slip',
                   'act:payroll.nav.report', 'act:payroll.nav.oplog',
                   'act:payroll.nav.config.items', 'act:payroll.nav.config.templates',
                   'act:payroll.nav.config.archives',
                   'act:payroll.nav.monthly.monthly', 'act:payroll.nav.monthly.pay',
                   'act:payroll.nav.monthly.settlements',
                   'act:payroll.nav.slip.batches', 'act:payroll.nav.slip.feedbacks',
                   'act:payroll.nav.slip.stats')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 薪资设置签 (V294 净零换点): 只授 finance, 其余角色数组净少 groups
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'finance' AND r.deleted = FALSE
   AND m.perms = 'act:payroll.nav.config.settings'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 13c. sys_field_data 载体 points 追加 (权威轨; act: 形才进 /me 的 can, 见 SysadminRoleQuery) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["act:payroll.nav.config", "act:payroll.nav.monthly", "act:payroll.nav.slip", "act:payroll.nav.report", "act:payroll.nav.oplog", "act:payroll.nav.config.items", "act:payroll.nav.config.templates", "act:payroll.nav.config.archives", "act:payroll.nav.monthly.monthly", "act:payroll.nav.monthly.pay", "act:payroll.nav.monthly.settlements", "act:payroll.nav.slip.batches", "act:payroll.nav.slip.feedbacks", "act:payroll.nav.slip.stats"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role
                   WHERE role_key IN ('finance', 'bdirector', 'gm', 'odirector', 'employee', 'staff', 'hr')
                     AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payroll.nav.config"]'::jsonb;

-- 薪资设置签载体点 (V294): 只给 finance 追加, 其余角色载体净少 groups
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["act:payroll.nav.config.settings"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'finance' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:payroll.nav.config.settings"]'::jsonb;

-- ---------- 14. 打卡解禁线刀② 追加块: V263 同值, 重放幂等 ----------
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 故本块必须排在 §4 之后重放一遍 (与 §11 V189 / §12 V235 / §13 V256 同款), 新库/老库终态一致。
-- A. App 打卡授面: checkin.punch.self 授全体业务角色 (排除 supplier 与 admin; 口径见 V263 头注)。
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

-- B. 门户撤点: attendance.punch.self 从唯一持有者 approval_staff 撤销 (该角色由 V106 迁移建,
--    不在本文件 §2 角色段, 其载体行也由迁移建 —— 本段对无该行的库 0 行 no-op)。
DELETE FROM sys_role_menu rm
 USING sys_role r, sys_menu m
 WHERE rm.role_id = r.id AND rm.menu_id = m.id
   AND r.role_key = 'approval_staff'
   AND m.perms = 'attendance.punch.self';

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         (SELECT COALESCE(jsonb_agg(e), '[]'::jsonb)
            FROM jsonb_array_elements(data->'points') e
           WHERE e <> '"attendance.punch.self"'::jsonb), TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND data->'points' @> '["attendance.punch.self"]'::jsonb;

-- ---------- 15. 基地任务点结授点刀 (2026-11-15) 追加块: 幂等 ----------
-- approval_staff (演示桥角色, seed_apr01/02/03 持有) 授 act:basetask.member ——
-- V219 建点默认只授 admin (permission-policy 基线), 演示库需任务负责人账号走 UI 点结链
-- (settle 端点 requireTaskLeader = leader 本人, admin 不可代; e2e 案例 base-settle-chain 用)。
-- 三件套同 §12 款式; 生产不灌 seed 不受影响。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '基地任务点结', 2, 'act:basetask.member', 40 FROM sys_menu p
 WHERE p.perms = 'page:base' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:basetask.member');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff' AND r.deleted = FALSE
   AND m.perms = 'act:basetask.member'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:basetask.member"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["act:basetask.member"]'::jsonb;

-- ---------- 16. 需求管理刀 (2026-11-19) 追加块: V274 同值, 重放幂等 ----------
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 故本块必须排在 §4 之后重放一遍 (与 V274 同 SQL), 新库/老库终态一致。
-- 菜单五行 (menu:demand/page:demand + 三点) 全员可见; 载体: 除 supplier 四个使用点, admin + act:demand.manage。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '需求管理', 1, 'demand', 'demand/index', 'menu:demand', 'target', 130, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:demand');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '需求管理页', 1, NULL, NULL, 'page:demand', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:demand'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:demand');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, v.name, 2, NULL, NULL, v.perms, NULL, v.order_num, 1, 0
  FROM sys_menu p,
       (VALUES ('提交与验收需求', 'act:demand.use', 10),
               ('受理与处理需求', 'act:demand.handle', 20),
               ('需求管理与导出', 'act:demand.manage', 30)) AS v(name, perms, order_num)
 WHERE p.perms = 'page:demand'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:demand', 'page:demand', 'act:demand.use', 'act:demand.handle', 'act:demand.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:demand", "page:demand", "act:demand.use", "act:demand.handle"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:demand"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:demand.manage"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:demand.manage"]'::jsonb;

-- ---------- 14. 日报结算权限点追加块: V288 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 —— 本块排在 §4 之后
-- 重放一遍, 新库/老库终态一致。四枚 report.settle.* 挂 page:attend (日报结算 = 考勤页内签),
-- 默认授 hr (现能操作考勤月报的角色) 与 admin; 旧全员统计 act:report.manage 下线 (D21),
-- 菜单/角色关联/载体点三处清干净。

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, v.name, 2, v.perms, v.order_num
  FROM sys_menu p,
       (VALUES ('日报结算查看', 'report.settle.view', 192),
               ('日报结算重算', 'report.settle.recalc', 193),
               ('日报结算确认', 'report.settle.confirm', 194),
               ('日报结算微调', 'report.settle.adjust', 195)) AS v(name, perms, order_num)
 WHERE p.perms = 'page:attend'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms IN ('report.settle.view', 'report.settle.recalc',
                   'report.settle.confirm', 'report.settle.adjust')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["report.settle.view", "report.settle.recalc", "report.settle.confirm", "report.settle.adjust"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id IN (SELECT id FROM sys_role WHERE role_key IN ('hr', 'admin') AND deleted = FALSE)
   AND NOT data->'points' @> '["report.settle.view"]'::jsonb;

DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'act:report.manage');

DELETE FROM sys_menu WHERE perms IN ('act:report.manage');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', (data->'points') - 'act:report.manage', TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' @> '["act:report.manage"]'::jsonb;

-- ---------- 15. 数据域页签权限点追加块: V310 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 —— 本块排在 §4 之后
-- 重放一遍, 新库/老库终态一致。11 个 act 点 (项目页签 5 挂 page:projects + 结算 6 挂 page:settle),
-- 默认授予按 docs/任务计划-数据域页签权限-2026-12-17.md §3.3 表; pa 仅 seed 建角色, 授权/载体段同批。

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我负责的（项目负责人）', 2, 'act:project.tab.pm', 210 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.pm');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我负责的（商务负责人）', 2, 'act:project.tab.biz', 211 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.biz');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我参与的（项目成员）', 2, 'act:project.tab.member', 212 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.member');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：我参与的（项目助理）', 2, 'act:project.tab.assistant', 213 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.assistant');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '项目页签：全部', 2, 'act:project.tab.all', 214 FROM sys_menu p
 WHERE p.perms = 'page:projects' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.tab.all');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：结算记录', 2, 'act:settle.tab.record', 220 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.record');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：结算单', 2, 'act:settle.tab.bill', 221 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.bill');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算页签：催促记录', 2, 'act:settle.tab.urge', 224 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.tab.urge');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '结算记录：全部', 2, 'act:settle.record.all', 225 FROM sys_menu p
 WHERE p.perms = 'page:settle' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.record.all');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:project.tab.pm'), ('pm', 'act:project.tab.pm'),
      ('admin', 'act:project.tab.biz'), ('business', 'act:project.tab.biz'),
      ('admin', 'act:project.tab.member'),
      ('admin', 'act:project.tab.assistant'), ('pa', 'act:project.tab.assistant'),
      ('admin', 'act:project.tab.all'), ('pdirector', 'act:project.tab.all'),
      ('bdirector', 'act:project.tab.all'), ('gm', 'act:project.tab.all'),
      ('odirector', 'act:project.tab.all'), ('finance', 'act:project.tab.all'),
      ('admin', 'act:settle.tab.record'), ('pm', 'act:settle.tab.record'),
      ('business', 'act:settle.tab.record'), ('finance', 'act:settle.tab.record'),
      ('pdirector', 'act:settle.tab.record'), ('bdirector', 'act:settle.tab.record'),
      ('gm', 'act:settle.tab.record'), ('odirector', 'act:settle.tab.record'),
      ('admin', 'act:settle.tab.bill'), ('business', 'act:settle.tab.bill'),
      ('finance', 'act:settle.tab.bill'), ('pdirector', 'act:settle.tab.bill'),
      ('bdirector', 'act:settle.tab.bill'), ('gm', 'act:settle.tab.bill'),
      ('odirector', 'act:settle.tab.bill'),
      ('admin', 'act:settle.tab.urge'), ('business', 'act:settle.tab.urge'),
      ('finance', 'act:settle.tab.urge'), ('pdirector', 'act:settle.tab.urge'),
      ('bdirector', 'act:settle.tab.urge'), ('gm', 'act:settle.tab.urge'),
      ('odirector', 'act:settle.tab.urge'),
      ('admin', 'act:settle.record.all'), ('business', 'act:settle.record.all'),
      ('finance', 'act:settle.record.all'), ('pdirector', 'act:settle.record.all'),
      ('bdirector', 'act:settle.record.all'), ('gm', 'act:settle.record.all'),
      ('odirector', 'act:settle.record.all')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || v.points, TRUE)
  FROM sys_role r,
       (VALUES
           ('admin', '["act:project.tab.pm", "act:project.tab.biz", "act:project.tab.member", "act:project.tab.assistant", "act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('business', '["act:project.tab.biz", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pm', '["act:project.tab.pm", "act:settle.tab.record"]'::jsonb),
           ('finance', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pdirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('bdirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('gm', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('odirector', '["act:project.tab.all", "act:settle.tab.record", "act:settle.tab.bill", "act:settle.tab.urge", "act:settle.record.all"]'::jsonb),
           ('pa', '["act:project.tab.assistant"]'::jsonb)
       ) AS v(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = v.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> v.points;

-- ---------- 16. 项目状态逆流转权限点追加块: V320 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 —— 本块排在 §4 之后
-- 重放一遍, 新库/老库终态一致。1 个 act 点挂 page:project, 默认授 admin/business/bdirector。

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '状态：已收款 → 执行中', 2, 'act:status.recycle', 0 FROM sys_menu p
 WHERE p.perms = 'page:project' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:status.recycle');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:status.recycle'), ('business', 'act:status.recycle'), ('bdirector', 'act:status.recycle')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:status.recycle"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('admin', 'business', 'bdirector')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:status.recycle"]'::jsonb;

-- ---------- 17. 公司资料树刀 (2026-12-16) 追加块: V323 同值, 重放幂等 ----------
-- 本文件 §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 故本块必须排在 §4 之后重放一遍 (与 §11 V189 / §16 V274 同款), 新库/老库终态一致。
-- 菜单两行 (menu:kbfiletree/page:kbfiletree) 挂 1173 行政组, kbfiles order 70→71 顺延;
-- 复用 act:kbfile.upload/deleteAny 不新造 act 点 (拍板); 全员可读语义 = 内部角色默认勾 menu 行,
-- supplier 两道外闸 (菜单不授 + 读键 denyBases) 不变。免 id INSERT..SELECT + NOT EXISTS 照 V323
-- (交付库序列已过 1233, 显式 id 会撞行, 照 §13 注; 对账脚本 reconcile-perm-dir 两侧同口径)。
-- §4 十内部角色快照已同批带 menu:kbfiletree; 本块载体 UPDATE 照 V323 base<>supplier 守卫
-- 覆盖派生角色 (approval_staff 等迁移建载体) 与 admin 载体 (快照不带, 重放追加, 照 menu:task 先例)。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1173, '云盘', 1, 'kbfiletree', 'kbfiletree/index', 'menu:kbfiletree', 'folder-tree', 71, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:kbfiletree');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '云盘页（目录树上传下载）', 1, NULL, NULL, 'page:kbfiletree', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:kbfiletree'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:kbfiletree');

-- admin 两行显式授 (菜单/页面; 基线恒通, 勾全留痕照 V65 先例)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:kbfiletree', 'page:kbfiletree')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 内部角色授 menu 行 (V65 授 2-12 + V66 收回 supplier(4) 的终态 = 2/3/5-12 十角色; 与 V323 同值)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:kbfiletree'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:kbfiletree"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:kbfiletree"]'::jsonb;

-- ---------- 18. 主数据删除权限点追加块 (2026-12-21): V327 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 本块排在 §4 之后重放一遍, 新库/老库终态一致。
-- 3 个 act 点 (act:customer.delete / act:project.delete / act:supplier.delete) 挂各自 page: 节点,
-- 默认授 admin / business / bdirector。

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除客户', 2, 'act:customer.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:customer' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:customer.delete');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除项目', 2, 'act:project.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:project' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:project.delete');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '申请删除供应商', 2, 'act:supplier.delete', 0 FROM sys_menu p
 WHERE p.perms = 'page:supplier' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:supplier.delete');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:customer.delete'), ('business', 'act:customer.delete'), ('bdirector', 'act:customer.delete'),
      ('admin', 'act:project.delete'), ('business', 'act:project.delete'), ('bdirector', 'act:project.delete'),
      ('admin', 'act:supplier.delete'), ('business', 'act:supplier.delete'), ('bdirector', 'act:supplier.delete')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('admin', 'business', 'bdirector')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb;

-- ---------- 20. 保密区薪酬管理权限点追加块 (2026-12-21): V333 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 会把迁移里追加的点集冲掉 ——
-- 本块排在 §4 之后重放一遍, 新库/老库终态一致。
-- 新菜单 menu:payroll-confidential / page:payroll-confidential + 查看点 act:payrollConf.view
-- + 15 页签点 act:payrollConf.nav.* + 9 写点 payrollConf.*; 默认只授 hr 角色。
-- 2026-12-23 菜单挪入人力资源管理中心: 父节点改挂 grp:G4 (旧名「人事」组) 组末, 同 V341/V344/§24。
-- ---------- 7. 权限点播种 (sys_menu + sys_role_menu + hr 载体 points 三轨双写, 幂等只增) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '保密区薪酬管理', 1, 'payroll-confidential', 'M19C', 'menu:payroll-confidential',
       'lock', 180, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G4'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:payroll-confidential');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '保密区薪酬管理', 1, NULL, NULL, 'page:payroll-confidential', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:payroll-confidential'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:payroll-confidential');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬查看', 2, 'act:payrollConf.view', 5 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.view');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资配置', 2, 'act:payrollConf.nav.config', 200 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：计薪与发放', 2, 'act:payrollConf.nav.monthly', 201 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：电子工资条', 2, 'act:payrollConf.nav.slip', 202 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：报表分析', 2, 'act:payrollConf.nav.report', 203 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.report');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：操作记录', 2, 'act:payrollConf.nav.oplog', 204 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.oplog');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资项目', 2, 'act:payrollConf.nav.config.items', 205 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.items');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：计薪模板', 2, 'act:payrollConf.nav.config.templates', 206 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.templates');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资设置', 2, 'act:payrollConf.nav.config.settings', 207 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.settings');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资档案', 2, 'act:payrollConf.nav.config.archives', 208 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.archives');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：月度计薪单', 2, 'act:payrollConf.nav.monthly.monthly', 210 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.monthly');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：工资发放', 2, 'act:payrollConf.nav.monthly.pay', 211 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.pay');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：离职结算', 2, 'act:payrollConf.nav.monthly.settlements', 212 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.settlements');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：发放记录', 2, 'act:payrollConf.nav.slip.batches', 213 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.batches');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：反馈记录', 2, 'act:payrollConf.nav.slip.feedbacks', 214 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.feedbacks');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：发放统计', 2, 'act:payrollConf.nav.slip.stats', 215 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.stats');

-- 9 个保密区写点 (真正写端点 @RequiresPoint 消费; 与普通 payroll.* 各自独立)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬归档', 2, 'payrollConf.archive.edit', 10 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.archive.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪资设置', 2, 'payrollConf.group.edit', 30 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.group.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬项目', 2, 'payrollConf.item.edit', 40 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.item.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区月度薪资', 2, 'payrollConf.monthly.edit', 70 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.monthly.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区工资发放批', 2, 'payrollConf.pay.edit', 80 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.pay.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬报表导出', 2, 'payrollConf.report.export', 90 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.report.export');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬结算单', 2, 'payrollConf.settlement.edit', 120 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.settlement.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区工资条批次', 2, 'payrollConf.slip.edit', 130 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.slip.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区计薪模板', 2, 'payrollConf.template.edit', 160 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.template.edit');

-- 默认只授 hr 角色 (管理员走通配; 其他角色不授)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN (
       'menu:payroll-confidential', 'page:payroll-confidential', 'act:payrollConf.view',
       'act:payrollConf.nav.config', 'act:payrollConf.nav.monthly', 'act:payrollConf.nav.slip',
       'act:payrollConf.nav.report', 'act:payrollConf.nav.oplog',
       'act:payrollConf.nav.config.items', 'act:payrollConf.nav.config.templates',
       'act:payrollConf.nav.config.settings', 'act:payrollConf.nav.config.archives',
       'act:payrollConf.nav.monthly.monthly', 'act:payrollConf.nav.monthly.pay',
       'act:payrollConf.nav.monthly.settlements',
       'act:payrollConf.nav.slip.batches', 'act:payrollConf.nav.slip.feedbacks',
       'act:payrollConf.nav.slip.stats',
       'payrollConf.archive.edit', 'payrollConf.group.edit', 'payrollConf.item.edit',
       'payrollConf.monthly.edit', 'payrollConf.pay.edit', 'payrollConf.report.export',
       'payrollConf.settlement.edit', 'payrollConf.slip.edit', 'payrollConf.template.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- hr 载体 points 追加 (act: 形进 /me can; 写点 bare 形照 V235 双写纪律)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE(data -> 'points', '[]'::jsonb)
         || COALESCE((
              SELECT jsonb_agg(to_jsonb(x.v))
                FROM unnest(ARRAY[
                    'menu:payroll-confidential', 'page:payroll-confidential', 'act:payrollConf.view',
                    'act:payrollConf.nav.config', 'act:payrollConf.nav.monthly', 'act:payrollConf.nav.slip',
                    'act:payrollConf.nav.report', 'act:payrollConf.nav.oplog',
                    'act:payrollConf.nav.config.items', 'act:payrollConf.nav.config.templates',
                    'act:payrollConf.nav.config.settings', 'act:payrollConf.nav.config.archives',
                    'act:payrollConf.nav.monthly.monthly', 'act:payrollConf.nav.monthly.pay',
                    'act:payrollConf.nav.monthly.settlements',
                    'act:payrollConf.nav.slip.batches', 'act:payrollConf.nav.slip.feedbacks',
                    'act:payrollConf.nav.slip.stats',
                    'payrollConf.archive.edit', 'payrollConf.group.edit', 'payrollConf.item.edit',
                    'payrollConf.monthly.edit', 'payrollConf.pay.edit', 'payrollConf.report.export',
                    'payrollConf.settlement.edit', 'payrollConf.slip.edit', 'payrollConf.template.edit',
                    'act:payrollConf.archive.edit', 'act:payrollConf.group.edit', 'act:payrollConf.item.edit',
                    'act:payrollConf.monthly.edit', 'act:payrollConf.pay.edit', 'act:payrollConf.report.export',
                    'act:payrollConf.settlement.edit', 'act:payrollConf.slip.edit', 'act:payrollConf.template.edit'
                ]) AS x(v)
               WHERE NOT COALESCE(data -> 'points', '[]'::jsonb) @> jsonb_build_array(to_jsonb(x.v))
            ), '[]'::jsonb),
         TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data -> 'points' IS NOT NULL
   AND jsonb_typeof(data -> 'points') = 'array';

DROP TABLE IF EXISTS _v333_conf_emp;
DROP TABLE IF EXISTS _v333_conf_dept;
DROP TABLE IF EXISTS _v333_group_map;
DROP TABLE IF EXISTS _v333_tpl_map;
DROP TABLE IF EXISTS _v333_item_map;
-- ---------- 19. 主数据删除权限点生产方言补块 (2026-12-21): V330 同值, 重放幂等 ----------
-- 生产 role_key 方言 business-director (dev 为 bdirector): V327/V330 迁移按 key 授点, 本块同值双写。
-- dev 无 business-director 角色 → 本块 0 行 no-op; 生产 Flyway-only 只跑迁移 V330。

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN sys_menu m ON m.perms IN ('act:customer.delete', 'act:project.delete', 'act:supplier.delete')
 WHERE r.role_key = 'business-director' AND r.deleted = FALSE
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = 'business-director'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:customer.delete","act:project.delete","act:supplier.delete"]'::jsonb;

-- ---------- 21. 人事员工档案编辑权限点追加块 (2026-12-23): V338 同值, 重放幂等 ----------
-- personnel 域员工写端点 @RequiresPoint("personnel.employee.edit") 原仅 admin 基线可过;
-- hr 角色旧 act:hr.edit 无端点消费 → 人力资源总监编辑员工信息 403。
-- 补目录点 act:personnel.employee.edit (挂 page:hr) + sys_role_menu 授权 hr/admin + 载体 points 追加。

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护员工信息', 2, 'act:personnel.employee.edit', 35 FROM sys_menu p
 WHERE p.perms = 'page:hr'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:personnel.employee.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms = 'act:personnel.employee.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:personnel.employee.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('hr', 'admin')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:personnel.employee.edit"]'::jsonb;

-- ---------- 22. 假期管理配置与余额维护权限点追加块 (2026-12-23): V339 同值, 重放幂等 ----------
-- 假期管理写端点挂 attendance.leave.manage / attendance.balance.edit (原仅 admin 基线);
-- hr 角色缺新点 → 人事角色编辑假期方案/假种/余额 403。
-- 补目录点 act:attendance.leave.manage + act:attendance.balance.edit (挂 page:hrleave) + 授 hr/admin。

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护假期配置与方案', 2, 'act:attendance.leave.manage', 40 FROM sys_menu p
 WHERE p.perms = 'page:hrleave'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:attendance.leave.manage');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '维护假期余额额度', 2, 'act:attendance.balance.edit', 41 FROM sys_menu p
 WHERE p.perms = 'page:hrleave'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:attendance.balance.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('hr', 'admin') AND r.deleted = FALSE
   AND m.perms IN ('act:attendance.leave.manage', 'act:attendance.balance.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || '["act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb,
         TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key IN ('hr', 'admin')
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb;

-- ---------- 23. 人力资源总监角色补挂四点 (2026-12-23): V340 同值, 重放幂等 ----------
-- 生产/测试库矩阵同步角色「人力资源总监」(按名称匹配, role_key 非 hr) 同挂员工编辑与假期配置点;
-- 与 scripts/perm-matrix/sync-config.json addPoints 同值(防矩阵重跑整替收走); dev 无此角色 0 行 no-op。

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || '["act:personnel.employee.edit","act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb,
         TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND TRIM(r.name) = '人力资源总监'
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:personnel.employee.edit","act:attendance.leave.manage","act:attendance.balance.edit"]'::jsonb;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE TRIM(r.name) = '人力资源总监' AND r.deleted = FALSE
   AND m.perms IN ('act:personnel.employee.edit', 'act:attendance.leave.manage',
                   'act:attendance.balance.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 24. 保密区薪酬管理菜单改挂人事目录组 (2026-12-23): V341/V344 同值, 重放幂等 ----------
-- 菜单整体自财务组挪到人力资源管理中心 (侧栏 web/src/menus.ts 同刀): 后端权限目录树无
-- 「人力资源管理中心」节点, 挂现有 grp:G4 (旧名「人事」, 组内末尾 order_num=180,
-- 因 V342 新增节点 160/170 排在其前); 名称/路径/权限键/默认授权不动。

UPDATE sys_menu m
   SET parent_id = g.id, order_num = 180
  FROM sys_menu g
 WHERE m.perms = 'menu:payroll-confidential'
   AND g.perms = 'grp:G4'
   AND (m.parent_id IS DISTINCT FROM g.id OR m.order_num IS DISTINCT FROM 180);

-- ---------- 25. 人力资源总监补齐人力资源管理中心缺失权限 (2026-12-23): V342 同值, 重放幂等 ----------
-- 补电子合同/行政资产菜单与页面节点 + 37 枚 act 按钮点 (org/personnel/attendance/recruitment/
-- approval/econtract/social/adminasset) + 授「人力资源总监」载体 points 与 sys_role_menu;
-- 并含目录既有 raw 点 approval.form.apply/review、attendance.confirm.self/punch.self 与 act:dict。

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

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

-- ---------- 26. 统一业务时间线菜单 (ticket 02): V355 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:timeline 授权。
-- 只读页不新增 act 点; admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, supplier 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '业务时间线', 1, 'timeline', 'timeline/index', 'menu:timeline', 'history', 65, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:timeline');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '业务时间线页（多维筛选与变更详情）', 1, NULL, NULL, 'page:timeline', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:timeline'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:timeline');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:timeline', 'page:timeline')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:timeline'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:timeline"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:timeline"]'::jsonb;

-- ---------- 27. 项目月度对账台账菜单 (ticket 08): V364 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:reconcile 授权。
-- 只读页不新增 act 点; admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, supplier 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '项目月度对账台账', 1, 'reconcile', 'reconcile/index', 'menu:reconcile', 'book-open', 66, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:reconcile');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '项目月度对账台账页（五项指标与来源下钻）', 1, NULL, NULL, 'page:reconcile', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:reconcile'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:reconcile');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:reconcile', 'page:reconcile')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:reconcile'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:reconcile"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:reconcile"]'::jsonb;

-- ---------- 28. 逐票结算开票差异核对权限点与读键脱敏 (ticket 07): V360 同值, 重放幂等 ----------
-- act 两枚挂 page:ar: explain 授 business/finance/admin, confirm 仅授 finance/admin (商务不可最终确认);
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照, 本块排在 §4 之后重放授权与读键金额基线。
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '填写结算开票差异说明 / 重新核对', 2, NULL, NULL, 'act:reconcile.explain', NULL, 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:ar'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.explain');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '确认结算开票差异', 2, NULL, NULL, 'act:reconcile.confirm', NULL, 11, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:ar'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.confirm');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND (
     (r.role_key = 'admin' AND m.perms IN ('act:reconcile.explain', 'act:reconcile.confirm'))
     OR (r.role_key = 'business' AND m.perms = 'act:reconcile.explain')
     OR (r.role_key = 'finance' AND m.perms IN ('act:reconcile.explain', 'act:reconcile.confirm'))
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:reconcile.explain"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('business', 'finance', 'admin')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT (f.data->'points') @> '["act:reconcile.explain"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:reconcile.confirm"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('finance', 'admin')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT (f.data->'points') @> '["act:reconcile.confirm"]'::jsonb;

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "reconInvoiceDiffs.invoiceAmount":"VISIBLE","reconInvoiceDiffs.linkedAmount":"VISIBLE",
  "reconInvoiceDiffs.diffAmount":"VISIBLE","reconInvoiceDiffs.confirmedDiff":"VISIBLE",
  "reconInvoiceDiffs.snapshots":"VISIBLE"}'::jsonb)
WHERE biz_object IN (
  'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
  'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance', 'sysadmin.field_acl_base.gm',
  'sysadmin.field_acl_base.pdirector', 'sysadmin.field_acl_base.odirector');

-- ---------- 29. 对账看板导出点 (ticket 09): V365 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 act:reconcile.export 授权。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '导出对账看板当前筛选结果', 2, 'act:reconcile.export', 231
  FROM sys_menu p
 WHERE p.perms = 'page:reconcile'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:reconcile.export');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'act:reconcile.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:reconcile.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12)
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:reconcile.export"]'::jsonb;

-- ---------- 30. 跨月对账异常与待办中心菜单 (ticket 10): V371 同值, 重放幂等 ----------
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:reconcileexceptions 授权。
-- 只读页不新增 act 点; admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, supplier 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '对账异常中心', 1, 'reconcileexceptions', 'reconcileexceptions/index',
       'menu:reconcileexceptions', 'alert-triangle', 67, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:reconcileexceptions');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '对账异常中心页（跨月待办与异常处理）', 1, NULL, NULL, 'page:reconcileexceptions', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:reconcileexceptions'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:reconcileexceptions');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:reconcileexceptions', 'page:reconcileexceptions')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:reconcileexceptions'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:reconcileexceptions"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:reconcileexceptions"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "reconcileExceptions.customerName":"VISIBLE",
     "reconcileExceptions.invoiceAmount":"VISIBLE",
     "reconcileExceptions.linkedAmount":"VISIBLE",
     "reconcileExceptions.diffAmount":"VISIBLE",
     "reconcileExceptions.confirmedDiff":"VISIBLE",
     "reconcileExceptions.receivableAmount":"VISIBLE",
     "reconcileExceptions.settleAmount":"VISIBLE",
     "reconcileExceptions.customerSettledAmount":"VISIBLE",
     "reconcileExceptions.overAmount":"VISIBLE",
     "reconcileExceptions.snapshots":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');


-- ---------- 31. 工作汇报升个人中心一级菜单权限点追加块 (2026-12-25): V375 同值, 重放幂等
-- 三枚权限点挂 page:workreport: viewAll/dept/whitelist;
-- 人力资源总监默认得 viewAll+whitelist, admin 三枚全给; dept 其余角色由管理员在角色维护勾选。
-- 部门汇报可见范围存角色载体 reportDeptIds (本块只授点, 部门范围由角色权限面板保存)。

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.order_num, 1, 0
  FROM sys_menu p,
       (VALUES ('查看全员工作汇报', 'act:report.viewAll', 10),
               ('查看部门工作汇报', 'act:report.dept', 11),
               ('管理工作汇报白名单', 'act:report.whitelist', 12)) AS v(name, perms, order_num)
 WHERE p.perms = 'page:workreport'
   AND NOT EXISTS (SELECT 1 FROM sys_menu m WHERE m.perms = v.perms);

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

-- ---------- 32. 工作汇报菜单/页面点补授块 (2026-12-25): V376 同值, 重放幂等
-- V203 迁移期只对当时既有载体追加 menu:workreport/page:workreport; §4 快照整替与新库
-- 先迁移后 seed 会让预置角色丢失两点 → 顶层菜单仅 admin 可见。本块排在 §4 后重放补齐:
-- 全部非供应商角色默认得两点 (填报对全体在职账号开放); supplier 不授 (读键 denyBases 同拦)。
UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["menu:workreport", "page:workreport"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
 WHERE f.biz_object = 'sysadmin.role'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND COALESCE(f.data->>'base', '') <> 'supplier';

-- ---------- 33. 独立询报价记录菜单 (ticket 03): V383 同值, 重放幂等
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:inquiry/page:inquiry/act:inquiry.edit 授权。
-- 只读+写点在 page:inquiry 下; finance 只读, 商务/三总监/管理员可写; supplier/employee/pm/hr 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '询报价记录', 1, 'inquiry', 'inquiry/index', 'menu:inquiry', 'file-text', 35, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:inquiry');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '询报价记录页（立项前询报价与项目追溯）', 1, NULL, NULL, 'page:inquiry', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:inquiry'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:inquiry');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '新建/编辑/标记未成交/关联项目', 2, 'act:inquiry.edit', 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:inquiry'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:inquiry.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:inquiry', 'page:inquiry', 'act:inquiry.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms IN ('menu:inquiry', 'page:inquiry')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:inquiry.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["menu:inquiry", "page:inquiry"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["menu:inquiry"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:inquiry.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:inquiry.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "inquiries.customerName":"VISIBLE",
     "inquiries.quotePrice":"VISIBLE",
     "inquiries.quoteAmount":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');

-- ---------- 34. 历史计价台账菜单 (ticket 06): V386 同值, 重放幂等
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:pricingHistory/page:pricingHistory/act:pricingHistory.export 授权。
-- admin/business/finance/四总监勾 menu+page+导出点; pm 只读 menu+page (执行侧视角, 无客户侧与导出); employee/hr/supplier 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '历史计价台账', 1, 'pricinghistory', 'pricinghistory/index', 'menu:pricingHistory', 'history', 36, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:pricingHistory');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '历史计价台账页（报价、参考价、结算与调价追溯）', 1, NULL, NULL, 'page:pricingHistory', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:pricingHistory'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:pricingHistory');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '导出历史计价台账当前筛选结果', 2, 'act:pricingHistory.export', 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:pricingHistory'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:pricingHistory.export');

-- ---------- 35. 项目全期预估与经营核算写点与字段基线 (ticket 07): V387 同值, 重放幂等
-- 写点 act:projectForecast.edit 挂 page:project (admin/finance/business/三总监);
-- 收入侧预估/结余/结果判定与收入调整历史默认 HIDE, 七个 money 基线录 VISIBLE;
-- 支出侧金额与调整历史登记 VISIBLE (执行侧可见). 载体行在 §4 整替, 本块排在其后追加授权与基线.
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '维护项目全期预估与核算确认', 2, 'act:projectForecast.edit', 40, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:project'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:projectForecast.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('admin', 'finance', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:projectForecast.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:pricingHistory', 'page:pricingHistory', 'act:pricingHistory.export')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector', 'pm')
   AND r.deleted = FALSE
   AND m.perms IN ('menu:pricingHistory', 'page:pricingHistory')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:pricingHistory.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["menu:pricingHistory", "page:pricingHistory"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector', 'pm')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["menu:pricingHistory"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:pricingHistory.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:pricingHistory.export"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:projectForecast.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'finance', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:projectForecast.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "pricingHistory.arPrice":"VISIBLE",
     "pricingHistory.customerAmount":"VISIBLE",
     "pricingHistory.customerName":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "projectForecast.revenueOriginalAmount":"VISIBLE",
     "projectForecast.revenueOriginalBasis":"VISIBLE",
     "projectForecast.revenueConfirmedAmount":"VISIBLE",
     "projectForecast.revenueRemainingAmount":"VISIBLE",
     "projectForecast.revenueRemainingBasis":"VISIBLE",
     "projectForecast.revenueLatestAmount":"VISIBLE",
     "projectForecast.revenueDeviationAmount":"VISIBLE",
     "projectForecast.revenueAdjustments":"VISIBLE",
     "projectForecast.expectedBalanceAmount":"VISIBLE",
     "projectForecast.confirmedBalanceAmount":"VISIBLE",
     "projectForecast.resultState":"VISIBLE",
     "projectForecast.resultStateText":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');

-- ---------- 36. 经营总览与多维经营分析菜单与字段基线 (ticket 08): V388 同值, 重放幂等
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 menu:operating 授权。
-- 只读分析面不新增 act 点; admin 两行显式授, 内部角色 2/3/5-12 默认勾 menu, supplier 不授;
-- 字段基线: 客户侧金额/收入预估/预计结余/供应商实际未付/待归属公共费用默认 HIDE, 七个 money 基线录 VISIBLE.
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '经营总览', 1, 'operating', 'operating/index', 'menu:operating', 'bar-chart-2', 68, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G2'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:operating');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '经营总览页（四段并列与多维经营分析）', 1, NULL, NULL, 'page:operating', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:operating');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:operating', 'page:operating')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:operating'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:operating"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:operating"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "operatingOverview.customerName":"VISIBLE",
     "operatingOverview.customerReceived":"VISIBLE",
     "operatingOverview.customerUnreceived":"VISIBLE",
     "operatingOverview.dualDiff":"VISIBLE",
     "operatingOverview.expectedBalanceAmount":"VISIBLE",
     "operatingOverview.ourInvoiced":"VISIBLE",
     "operatingOverview.overdueAmount":"VISIBLE",
     "operatingOverview.pendingExpenseAmount":"VISIBLE",
     "operatingOverview.pendingExpenseCashPaid":"VISIBLE",
     "operatingOverview.projectBalance":"VISIBLE",
     "operatingOverview.projectReceivable":"VISIBLE",
     "operatingOverview.publicExpenseAmount":"VISIBLE",
     "operatingOverview.publicExpenseCashPaid":"VISIBLE",
     "operatingOverview.resultState":"VISIBLE",
     "operatingOverview.resultStateText":"VISIBLE",
     "operatingOverview.revenueConfirmedAmount":"VISIBLE",
     "operatingOverview.revenueDeviationAmount":"VISIBLE",
     "operatingOverview.revenueLatestAmount":"VISIBLE",
     "operatingOverview.revenueOriginalAmount":"VISIBLE",
     "operatingOverview.revenueRemainingAmount":"VISIBLE",
     "operatingOverview.supplierActualUnpaid":"VISIBLE",
     "operatingOverview.supplierBillUnpaidBalance":"VISIBLE",
     "operatingOverview.supplierFormedUnpaid":"VISIBLE",
     "operatingOverview.supplierPaidCash":"VISIBLE",
     "operatingOverview.supplierPartialRemaining":"VISIBLE",
     "operatingOverview.supplierUnbilledSettled":"VISIBLE",
     "operatingAnalysis.customerName":"VISIBLE",
     "operatingAnalysis.customerReceived":"VISIBLE",
     "operatingAnalysis.customerUnreceived":"VISIBLE",
     "operatingAnalysis.dualDiff":"VISIBLE",
     "operatingAnalysis.expectedBalanceAmount":"VISIBLE",
     "operatingAnalysis.expenseAmount":"VISIBLE",
     "operatingAnalysis.ourInvoiced":"VISIBLE",
     "operatingAnalysis.overdueAmount":"VISIBLE",
     "operatingAnalysis.projectBalance":"VISIBLE",
     "operatingAnalysis.projectReceivable":"VISIBLE",
     "operatingAnalysis.revenueDeviationAmount":"VISIBLE",
     "operatingAnalysis.revenueLatestAmount":"VISIBLE",
     "operatingAnalysis.supplierActualUnpaid":"VISIBLE",
     "operatingAnalysis.supplierPaidCash":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');

-- ---------- 37. 经营看板个人视图与导出权限 (ticket 09): V389 同值, 重放幂等
-- §4 载体行是 ON CONFLICT DO UPDATE 整替快照; 本块排在 §4 之后重放 act:operating.view / act:operating.export 授权。
-- 个人视图点授全部内部角色; 导出点授 admin/business/finance/三总监+odirector; supplier 不授.
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '新增或维护个人经营看板视图', 2, 'act:operating.view', 11, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:operating.view');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '导出当前经营看板视图', 2, 'act:operating.export', 12, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:operating.export');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'act:operating.view'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:operating.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:operating.view"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND COALESCE(r.role_key, '') <> 'supplier'
   AND COALESCE(f.data->>'base', '') <> 'supplier'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:operating.view"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:operating.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:operating.export"]'::jsonb;

-- ---------- 38. 结算申请删除权限点 (2026-12-25): V392 同值, 重放幂等
-- 提交后删除独立点 act:settle.delete, 默认只授 admin; 草稿删除仍走 act:settle.apply.
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '删除结算申请', 2, 'act:settle.delete', 13, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:settle'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:settle.delete');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms = 'act:settle.delete'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:settle.delete"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'admin'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:settle.delete"]'::jsonb;

-- ---------- 39. 旧月报与付款许可权限点下线 (ticket 06): V421 同值, 重放幂等 ----------
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu
                    WHERE perms IN ('act:settle.permit', 'act:settle.tab.projMonth', 'act:settle.tab.payMonth'));
DELETE FROM sys_menu WHERE perms IN ('act:settle.permit', 'act:settle.tab.projMonth', 'act:settle.tab.payMonth');
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' NOT IN ('act:settle.permit', 'act:settle.tab.projMonth',
                                              'act:settle.tab.payMonth')), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND (data->'points' @> '["act:settle.permit"]'::jsonb
        OR data->'points' @> '["act:settle.tab.projMonth"]'::jsonb
        OR data->'points' @> '["act:settle.tab.payMonth"]'::jsonb);

-- ---------- 40. 基地经营一级菜单与 6 组粗粒度功能权限 (ticket 01): V451 同值, 重放幂等 ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '基地经营', 1, 'base-operating', 'base-operating/index', 'menu:base-operating', 'building-2', 125, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:base-operating');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '基地经营页', 1, NULL, NULL, 'page:base-operating', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:base-operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:base-operating');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.ord, 1, 0
  FROM sys_menu p,
       (VALUES
           ('基地经营查看与导出（不含逐人工资）', 'act:baseoperating.view', 11),
           ('基地任务与内部结算维护', 'act:baseoperating.task', 12),
           ('基地支出与经营微调维护', 'act:baseoperating.expense', 13),
           ('基地支出付款登记', 'act:baseoperating.payment', 14),
           ('基地薪酬核算', 'act:baseoperating.payroll', 15),
           ('基地薪酬发放确认', 'act:baseoperating.payconfirm', 16)
       ) AS v(name, perms, ord)
 WHERE p.perms = 'page:base-operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN (
       'menu:base-operating', 'page:base-operating',
       'act:baseoperating.view', 'act:baseoperating.task',
       'act:baseoperating.expense', 'act:baseoperating.payment',
       'act:baseoperating.payroll', 'act:baseoperating.payconfirm'
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(
                 '["menu:base-operating", "page:base-operating", "act:baseoperating.view", "act:baseoperating.task", "act:baseoperating.expense", "act:baseoperating.payment", "act:baseoperating.payroll", "act:baseoperating.payconfirm"]'::jsonb
               ) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'admin'
   AND jsonb_typeof(f.data->'points') = 'array';

-- ---------- 41. 任务量填报菜单 (V475 双写, 重放幂等) ----------
-- 全部非供应商角色默认授予 menu:base-daily/page:base-daily (填报写口走当事人业务闸); supplier 不授。
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '任务量填报', 1, 'base-daily', 'base-daily/index', 'menu:base-daily', 'calendar-check', 126, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:base-daily');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '任务量填报页', 1, NULL, NULL, 'page:base-daily', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:base-daily'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:base-daily');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND r.role_key <> 'supplier'
   AND m.perms IN ('menu:base-daily', 'page:base-daily')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["menu:base-daily", "page:base-daily"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
 WHERE f.biz_object = 'sysadmin.role'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND COALESCE(f.data->>'base', '') <> 'supplier';

-- ---------- 42. 扩展阶段页签权限点与显式查看/全量点 (V483 双写, 重放幂等) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.ord, 1, 0
  FROM (VALUES
      ('page:customers', '客户页签：我负责的（商务）', 'act:customer.tab.biz', 210),
      ('page:customers', '客户页签：全部', 'act:customer.tab.all', 211),
      ('page:customers', '客户名称映射查看', 'act:customer.map.view', 212),
      ('page:contracts', '合同页签：我负责的', 'act:contract.tab.owner', 210),
      ('page:contracts', '合同页签：全部', 'act:contract.tab.all', 211),
      ('page:settle', '结算单页签：我负责的（商务）', 'act:settle.bill.biz', 226),
      ('page:settle', '结算单页签：全部', 'act:settle.bill.all', 227),
      ('page:settle', '供应商结算余额查看', 'act:settle.balance.view', 228),
      ('page:reim', '报销页签：我发起的', 'act:reim.tab.mine', 210),
      ('page:reim', '报销页签：全部', 'act:reim.tab.all', 211),
      ('page:inquiry', '询报价记录查看', 'act:inquiry.view', 210),
      ('page:pricingHistory', '历史计价台账：全部', 'act:pricingHistory.all', 210),
      ('page:assets', '固定资产台账/流转/维修/预警查看', 'act:asset.view', 210),
      ('page:coacct', '公司账户查看', 'act:coacct.view', 210),
      ('page:bank', '银行流水查看', 'act:bank.view', 210)
  ) AS v(parent_perms, name, perms, ord)
  JOIN sys_menu p ON p.perms = v.parent_perms
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('admin', 'act:customer.tab.biz'), ('business', 'act:customer.tab.biz'), ('bdirector', 'act:customer.tab.biz'),
      ('admin', 'act:customer.tab.all'), ('gm', 'act:customer.tab.all'), ('bdirector', 'act:customer.tab.all'),
      ('pdirector', 'act:customer.tab.all'), ('odirector', 'act:customer.tab.all'), ('business', 'act:customer.tab.all'),
      ('finance', 'act:customer.tab.all'), ('hr', 'act:customer.tab.all'),
      ('admin', 'act:customer.map.view'), ('gm', 'act:customer.map.view'), ('bdirector', 'act:customer.map.view'),
      ('pdirector', 'act:customer.map.view'), ('odirector', 'act:customer.map.view'), ('business', 'act:customer.map.view'),
      ('finance', 'act:customer.map.view'), ('hr', 'act:customer.map.view'),
      ('admin', 'act:contract.tab.owner'), ('business', 'act:contract.tab.owner'), ('bdirector', 'act:contract.tab.owner'),
      ('pm', 'act:contract.tab.owner'), ('pa', 'act:contract.tab.owner'), ('employee', 'act:contract.tab.owner'),
      ('admin', 'act:contract.tab.all'), ('gm', 'act:contract.tab.all'), ('bdirector', 'act:contract.tab.all'),
      ('pdirector', 'act:contract.tab.all'), ('odirector', 'act:contract.tab.all'), ('business', 'act:contract.tab.all'),
      ('finance', 'act:contract.tab.all'), ('hr', 'act:contract.tab.all'),
      ('admin', 'act:settle.bill.biz'), ('business', 'act:settle.bill.biz'), ('bdirector', 'act:settle.bill.biz'),
      ('admin', 'act:settle.bill.all'), ('gm', 'act:settle.bill.all'), ('bdirector', 'act:settle.bill.all'),
      ('pdirector', 'act:settle.bill.all'), ('odirector', 'act:settle.bill.all'), ('business', 'act:settle.bill.all'),
      ('finance', 'act:settle.bill.all'), ('hr', 'act:settle.bill.all'),
      ('admin', 'act:settle.balance.view'), ('gm', 'act:settle.balance.view'), ('bdirector', 'act:settle.balance.view'),
      ('pdirector', 'act:settle.balance.view'), ('odirector', 'act:settle.balance.view'), ('business', 'act:settle.balance.view'),
      ('finance', 'act:settle.balance.view'),
      ('admin', 'act:reim.tab.mine'), ('gm', 'act:reim.tab.mine'), ('bdirector', 'act:reim.tab.mine'),
      ('pdirector', 'act:reim.tab.mine'), ('odirector', 'act:reim.tab.mine'), ('business', 'act:reim.tab.mine'),
      ('finance', 'act:reim.tab.mine'), ('hr', 'act:reim.tab.mine'),
      ('pm', 'act:reim.tab.mine'), ('pa', 'act:reim.tab.mine'), ('employee', 'act:reim.tab.mine'),
      ('admin', 'act:reim.tab.all'), ('gm', 'act:reim.tab.all'), ('bdirector', 'act:reim.tab.all'),
      ('pdirector', 'act:reim.tab.all'), ('odirector', 'act:reim.tab.all'), ('business', 'act:reim.tab.all'),
      ('finance', 'act:reim.tab.all'), ('hr', 'act:reim.tab.all'),
      ('admin', 'act:inquiry.view'), ('gm', 'act:inquiry.view'), ('bdirector', 'act:inquiry.view'),
      ('pdirector', 'act:inquiry.view'), ('odirector', 'act:inquiry.view'), ('business', 'act:inquiry.view'),
      ('finance', 'act:inquiry.view'),
      ('admin', 'act:pricingHistory.all'), ('gm', 'act:pricingHistory.all'), ('bdirector', 'act:pricingHistory.all'),
      ('pdirector', 'act:pricingHistory.all'), ('odirector', 'act:pricingHistory.all'), ('business', 'act:pricingHistory.all'),
      ('finance', 'act:pricingHistory.all'),
      ('admin', 'act:asset.view'), ('gm', 'act:asset.view'), ('bdirector', 'act:asset.view'),
      ('odirector', 'act:asset.view'), ('pdirector', 'act:asset.view'), ('hr', 'act:asset.view'),
      ('assetadmin', 'act:asset.view'),
      ('finance', 'act:coacct.view'), ('admin', 'act:coacct.view'), ('bdirector', 'act:coacct.view'),
      ('gm', 'act:coacct.view'), ('odirector', 'act:coacct.view'),
      ('finance', 'act:bank.view'), ('admin', 'act:bank.view'), ('bdirector', 'act:bank.view'),
      ('gm', 'act:bank.view'), ('odirector', 'act:bank.view')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(g.points) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r,
       (VALUES
           ('admin', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('gm', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('bdirector', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('pdirector', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view"]'::jsonb),
           ('odirector', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('business', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all"]'::jsonb),
           ('finance', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('hr', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:reim.tab.mine", "act:reim.tab.all", "act:asset.view"]'::jsonb),
           ('pm', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('pa', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('employee', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('assetadmin', '["act:asset.view"]'::jsonb)
       ) AS g(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = g.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array';

-- ---------- 43. 恢复阶段数据域零漂移补点 (V489 双写, 重放幂等) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      ('business', 'act:project.tab.all'),
      ('hr', 'act:project.tab.all'), ('hr', 'act:settle.record.all'),
      ('approval_staff', 'act:project.tab.pm'), ('approval_staff', 'act:project.tab.member'),
      ('approval_staff', 'act:project.tab.assistant'), ('approval_staff', 'act:contract.tab.owner'),
      ('approval_staff', 'act:reim.tab.mine'), ('approval_staff', 'act:settle.bill.biz'),
      ('pa', 'act:project.tab.pm'), ('pa', 'act:project.tab.member'), ('pa', 'act:project.tab.assistant'),
      ('pa', 'act:settle.bill.biz'),
      ('employee', 'act:project.tab.pm'), ('employee', 'act:project.tab.member'),
      ('employee', 'act:project.tab.assistant'), ('employee', 'act:settle.bill.biz'),
      ('assetadmin', 'act:project.tab.pm'), ('assetadmin', 'act:project.tab.member'),
      ('assetadmin', 'act:project.tab.assistant'), ('assetadmin', 'act:contract.tab.owner'),
      ('assetadmin', 'act:reim.tab.mine'), ('assetadmin', 'act:settle.bill.biz'),
      ('pm', 'act:settle.bill.biz')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(g.points) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r,
       (VALUES
           ('business', '["act:project.tab.all"]'::jsonb),
           ('hr', '["act:project.tab.all", "act:settle.record.all"]'::jsonb),
           ('approval_staff', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:contract.tab.owner", "act:reim.tab.mine", "act:settle.bill.biz"]'::jsonb),
           ('pa', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:settle.bill.biz"]'::jsonb),
           ('employee', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:settle.bill.biz"]'::jsonb),
           ('assetadmin', '["act:project.tab.pm", "act:project.tab.member", "act:project.tab.assistant", "act:contract.tab.owner", "act:reim.tab.mine", "act:settle.bill.biz"]'::jsonb),
           ('pm', '["act:settle.bill.biz"]'::jsonb)
       ) AS g(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = g.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array';

-- =====================================================================
-- V174__approval_component_preset.sql — 审批控件化重构刀1 (让号: V173 已被数据治理刀占用): 统一模板载体 (2026-10-29 grilling 拍板):
--   * hros_approval_custom_type 语义升级为「审批流程模板」表 (表名/读键不动, 金矩阵零变化):
--     加 component (业务组件键, NULL = 纯自定义; 键域闸在 server ApprovalComponentEnum 单源,
--     不落 CHECK —— 组件清单随枚举演进) + preset (系统预设行, 内置 19 型各一行)。
--   * 19 组件预设行 seed (form_type = 内置码 1/2/3/4/9/10/11/12/13/30/32/40~44/100/101/103,
--     preset = TRUE, ext = 空控件清单 —— 组件字段组不存 DB, 读口按枚举动态注入, 改能力表
--     零迁移)。幂等 WHERE NOT EXISTS (画布保存/存量行不受影响)。
--   * 存量自定义型原位零迁移 (component = NULL, preset = FALSE); 在途单 ext.ctrls 快照契约
--     不动。零行为变化: 发起闸/维度预设/类型放行/金额闸全部按 formType >= 2000 分叉,
--     preset 行 (1~103) 不进任何 custom 分支; preset.enabled v1 只作模板行自身启停
--     (设计器展示态), 不接发起闸。
--   * 绑定三控件 (member/dept/leaveType) 为控件池常量扩, 无 schema 变化 (值闸 = 各自
--     RefMapper 存在性投影, 见 ApprovalCtrlBindingGate)。
--   * 权限面零变化: 无新端点无新点 (读键 KEY_CUSTOM_TYPE / 写点 approval.flowdef.edit 复用)。
-- =====================================================================

ALTER TABLE hros_approval_custom_type
    ADD COLUMN component VARCHAR(40),
    ADD COLUMN preset BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN hros_approval_custom_type.component IS
    '业务组件键 (NULL = 纯自定义; 键域 = ApprovalComponentEnum 单源, 19 预设组件)';
COMMENT ON COLUMN hros_approval_custom_type.preset IS
    '系统预设行 (内置 19 型各一; 仅可改名/启停, 表单与删除锁 APR-1100/1101)';

COMMENT ON TABLE hros_approval_custom_type IS
    '审批流程模板 (控件化重构统一载体: 19 组件预设行 + 用户自建行; form_type 2000+ 服务端发号, 软删)';

INSERT INTO hros_approval_custom_type (form_type, name, remark, enabled, component, preset, ext)
SELECT t.form_type, t.name, t.remark, TRUE, t.component, TRUE, '{"controls":[],"meta":{}}'::jsonb
FROM (VALUES
    (1,   '录用',     '人事组件: 发起入口在员工管理',                'hire'),
    (2,   '转正',     '人事组件: 发起入口在员工管理',                'regular'),
    (3,   '离职',     '人事组件: 通过后回写建离职单',                'resign'),
    (4,   '调岗',     '人事组件: 发起入口在员工管理',                'transfer'),
    (9,   '请假',     '假勤组件: 假期类型绑假种表, 通过后重算日结/月报', 'leave'),
    (10,  '公出',     '假勤组件: 通过后计入考勤',                    'outing'),
    (11,  '出差',     '假勤组件: 通过后计入考勤',                    'trip'),
    (12,  '加班',     '假勤组件: 通过后入读时派生口径 (月报)',         'overtime'),
    (13,  '补卡',     '假勤组件: 通过后补打卡流水并重算',             'patchCard'),
    (30,  '调班',     '假勤组件',                                   'shiftSwap'),
    (32,  '销假',     '假勤组件: 销假原单号关联请假单',               'cancelLeave'),
    (40,  '资产领用', '资产组件: 通过后落资产流转',                   'assetIssue'),
    (41,  '资产租借', '资产组件: 通过后落资产流转',                   'assetLoan'),
    (42,  '资产归还', '资产组件: 通过后落资产流转',                   'assetReturn'),
    (43,  '资产维修', '资产组件: 通过后落资产流转',                   'assetRepair'),
    (44,  '资产报废', '资产组件: 通过后落资产流转',                   'assetScrap'),
    (100, '入职定薪', '薪酬组件: 发起入口在薪酬模块 (档案变更审批)',    'payrollEnroll'),
    (101, '薪资调整', '薪酬组件: 发起入口在薪酬模块 (档案变更审批)',    'payrollAdjust'),
    (103, '薪资发放', '薪酬组件: 发起入口在薪酬模块 (发放批审批)',      'payrollPay')
) AS t(form_type, name, remark, component)
WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type c
                   WHERE c.form_type = t.form_type AND c.deleted = FALSE);

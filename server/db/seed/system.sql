-- =====================================================================
-- db/seed/system.sql — 系统配置域演示数据 (D-sys)
--   数据源: docs/api-samples/system-bootstrap.json (2026-09-21 抓包) + docs/dom/system.md
--   性质: migration 外的手工 seed (backend-plan「S2 完全不做业务 seed」), 只灌 dev 工作库;
--         幂等 = 先物理删本域覆盖的行再插, 不被应用调用 (应用侧一律逻辑删, §2.6-7)。
--   用法: psql "$OA_DB_URL" -U oa -f db/seed/system.sql
--
--   覆盖: 19 个展示类字典 + tag_project 22 个项目标签 + payer 打款公司明细(ext_json)
--         + 4 条推送渠道 + 8 条自定义工作流 (抓包 workflows 逐字) + 1 条系统参数 settle.expected_day
--   归并: V5 遗留字典类型 pay_company (snake_case, 与抓包 payer 同义) 直接删除, 由本 seed
--         以抓包编码 payer 重建 —— 避免 DICT 出现两个同义键 (契约 §5-⑥)。
--         V2/V8/V9/V10/V13 的其余遗留类型 (customer_industry / supplier_category /
--         id_card_type / acceptance_stage / data_type / unit) 不删: 划归各域自行处置,
--         其中 unit 与本域白名单编码撞名且无行 → 本 seed 直接补值为抓包 unit 五项。
-- =====================================================================

BEGIN;

-- ---------------------------------------------------------------------
-- 1. 清场 (本域所有键)
-- ---------------------------------------------------------------------
DELETE FROM sys_dict_data WHERE dict_type IN (
    'tagCat','dataType','costL2','costL1','payNote','deduct','invType','payWay','payer',
    'unit','taxRate','status','teamCat','teamType','industry','acceptStage','bankList',
    'acctKind','idType','tag_project','pay_company');
DELETE FROM sys_dict_type WHERE dict_type IN (
    'tagCat','dataType','costL2','costL1','payNote','deduct','invType','payWay','payer',
    'unit','taxRate','status','teamCat','teamType','industry','acceptStage','bankList',
    'acctKind','idType','pay_company');

-- ---------------------------------------------------------------------
-- 2. 字典类型 (19 条; tag_project 由 V5 建好, 名称「项目标签」正是抓包 tagCat 的唯一值)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark) VALUES
    ('标签分类', 'tagCat', 0, '系统配置-标签管理页签的分类来源 (值须与 tag_ 前缀类型名一致)'),
    ('标注数据类型', 'dataType', 0, '项目计价行的数据类型'),
    ('成本二级维度', 'costL2', 0, '成本台账/财务看板派生用'),
    ('成本一级维度', 'costL1', 0, '成本台账/财务看板派生用'),
    ('打款备注', 'payNote', 0, '报销财务审批定档用'),
    ('抵扣方式', 'deduct', 0, '进项发票抵扣'),
    ('发票类型', 'invType', 0, '销项/进项发票'),
    ('付款周期', 'payWay', 0, '结算付款周期 (原「付款方式」2026-11-17 改名; dict_value 存内部码 MONTHLY_MID…, DICT 输出 {t,v})'),
    ('付款主体', 'payer', 0, '结算单甲方信息取自 ext_json (原站 pay_company 归并而来)'),
    ('计价单位', 'unit', 0, '项目计价行单位'),
    ('税率档位', 'taxRate', 0, '开票税率'),
    ('通用状态', 'status', 0, '展示类枚举 (业务流转状态不在此, 见页面顶部说明)'),
    ('团队分类', 'teamCat', 0, '供应商团队分类'),
    ('团队类型', 'teamType', 0, '企业/个人'),
    ('行业', 'industry', 0, '客户行业'),
    ('验收环节', 'acceptStage', 0, '项目验收环节有序多选'),
    ('银行列表', 'bankList', 0, '银行账户开户行'),
    ('账户类型', 'acctKind', 0, '普通账户/还款账户'),
    ('证件类型', 'idType', 0, '供应商负责人证件');

-- ---------------------------------------------------------------------
-- 3. 字典数据 (顺序即抽屉行序; payWay 带内部码, payer 带 ext_json)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, ext_json)
SELECT v.code, v.label, v.val, v.ord * 10, v.ext FROM (VALUES
    -- 标签分类
    ('tagCat', '项目标签', '项目标签', 1, NULL::jsonb),
    -- 标注数据类型
    ('dataType', '短视频分类', '短视频分类', 1, NULL), ('dataType', '关键帧抽取', '关键帧抽取', 2, NULL),
    ('dataType', '商品图像框选', '商品图像框选', 3, NULL), ('dataType', '文本情感', '文本情感', 4, NULL),
    ('dataType', '点云 3D 框', '点云 3D 框', 5, NULL), ('dataType', '语音转写', '语音转写', 6, NULL),
    -- 成本二级/一级维度
    ('costL2', '人工成本', '人工成本', 1, NULL), ('costL2', '项目成本', '项目成本', 2, NULL),
    ('costL2', '管理成本', '管理成本', 3, NULL), ('costL2', '—', '—', 4, NULL),
    ('costL1', '生产成本', '生产成本', 1, NULL), ('costL1', '财务成本', '财务成本', 2, NULL),
    ('costL1', '税费成本', '税费成本', 3, NULL),
    -- 打款备注
    ('payNote', '费用报销', '费用报销', 1, NULL), ('payNote', '差旅费报销', '差旅费报销', 2, NULL),
    ('payNote', '技术服务费', '技术服务费', 3, NULL), ('payNote', '工资', '工资', 4, NULL),
    ('payNote', '服务费', '服务费', 5, NULL),
    -- 抵扣方式 / 发票类型
    ('deduct', '全额抵扣', '全额抵扣', 1, NULL), ('deduct', '不抵扣', '不抵扣', 2, NULL),
    ('deduct', '待认证', '待认证', 3, NULL),
    ('invType', '专票', '专票', 1, NULL), ('invType', '普票', '普票', 2, NULL),
    -- 付款周期 (label 中文、value 内部码 → DICT.payWay 出 {t,v}; 2026-11-17 由「付款方式」改名)
    ('payWay', '月中（15日）全付', 'MONTHLY_MID', 1, NULL),
    ('payWay', '月末全付', 'MONTHLY_END', 2, NULL),
    ('payWay', '月中月末各半', 'HALF_HALF', 3, NULL),
    -- 付款主体 (ext_json = 抓包 payerInfo)
    ('payer', '镇江嘉创', '镇江嘉创', 1,
     '{"full":"镇江嘉创网络科技有限公司","addr":"江苏省镇江市京口区学府路 88 号","tel":"0511-8866****"}'::jsonb),
    ('payer', '毕节嘉创', '毕节嘉创', 2,
     '{"full":"毕节嘉创数据服务有限公司","addr":"贵州省毕节市七星关区碧阳大道 22 号","tel":"0857-8322****"}'::jsonb),
    ('payer', '马鞍山', '马鞍山', 3,
     '{"full":"马鞍山嘉创信息技术有限公司","addr":"安徽省马鞍山市雨山区湖东路 168 号","tel":"0555-2255****"}'::jsonb),
    -- 计价单位
    ('unit', '条', '条', 1, NULL), ('unit', '张', '张', 2, NULL), ('unit', '帧', '帧', 3, NULL),
    ('unit', '分钟', '分钟', 4, NULL), ('unit', '小时', '小时', 5, NULL),
    -- 税率档位 / 通用状态
    ('taxRate', '13%', '13%', 1, NULL), ('taxRate', '9%', '9%', 2, NULL), ('taxRate', '6%', '6%', 3, NULL),
    ('taxRate', '3%', '3%', 4, NULL), ('taxRate', '1%', '1%', 5, NULL),
    ('status', '启用', '启用', 1, NULL), ('status', '停用', '停用', 2, NULL),
    -- 团队分类 / 团队类型
    ('teamCat', '标注团队', '标注团队', 1, NULL), ('teamCat', '采集团队', '采集团队', 2, NULL),
    ('teamCat', '技术外包', '技术外包', 3, NULL), ('teamCat', '咨询', '咨询', 4, NULL),
    ('teamCat', '采集+标注团队', '采集+标注团队', 5, NULL),
    ('teamType', '企业', '企业', 1, NULL), ('teamType', '个人', '个人', 2, NULL),
    -- 行业
    ('industry', '短视频', '短视频', 1, NULL), ('industry', '电商', '电商', 2, NULL),
    ('industry', '游戏', '游戏', 3, NULL), ('industry', '自动驾驶', '自动驾驶', 4, NULL),
    ('industry', '金融', '金融', 5, NULL), ('industry', '教育', '教育', 6, NULL),
    -- 验收环节
    ('acceptStage', '数据采集', '数据采集', 1, NULL), ('acceptStage', '数据清洗', '数据清洗', 2, NULL),
    ('acceptStage', '标注', '标注', 3, NULL), ('acceptStage', '质检', '质检', 4, NULL),
    ('acceptStage', '返修', '返修', 5, NULL), ('acceptStage', '验收', '验收', 6, NULL),
    -- 银行列表
    ('bankList', '工商银行', '工商银行', 1, NULL), ('bankList', '建设银行', '建设银行', 2, NULL),
    ('bankList', '江苏银行', '江苏银行', 3, NULL), ('bankList', '浦发银行', '浦发银行', 4, NULL),
    ('bankList', '招商银行', '招商银行', 5, NULL), ('bankList', '农商银行', '农商银行', 6, NULL),
    ('bankList', '中国银行', '中国银行', 7, NULL), ('bankList', '交通银行', '交通银行', 8, NULL),
    ('bankList', '农业银行', '农业银行', 9, NULL), ('bankList', '邮储银行', '邮储银行', 10, NULL),
    ('bankList', '中信银行', '中信银行', 11, NULL), ('bankList', '兴业银行', '兴业银行', 12, NULL),
    ('bankList', '民生银行', '民生银行', 13, NULL), ('bankList', '光大银行', '光大银行', 14, NULL),
    ('bankList', '平安银行', '平安银行', 15, NULL),
    ('bankList', '华夏银行', '华夏银行', 16, NULL), ('bankList', '广发银行', '广发银行', 17, NULL),
    ('bankList', '浙商银行', '浙商银行', 18, NULL), ('bankList', '渤海银行', '渤海银行', 19, NULL),
    ('bankList', '恒丰银行', '恒丰银行', 20, NULL),
    -- 账户类型 / 证件类型
    ('acctKind', '普通账户', '普通账户', 1, NULL), ('acctKind', '还款账户', '还款账户', 2, NULL),
    ('idType', '身份证', '身份证', 1, NULL), ('idType', '护照', '护照', 2, NULL),
    ('idType', '港澳通行证', '港澳通行证', 3, NULL),
    -- 项目标签 (tag_project: 类型由 V5 建, 值即 DICT.tagVals["项目标签"] 22 项)
    ('tag_project', '图像标注', '图像标注', 1, NULL), ('tag_project', '点云标注', '点云标注', 2, NULL),
    ('tag_project', '语音转写', '语音转写', 3, NULL), ('tag_project', '数据采集', '数据采集', 4, NULL),
    ('tag_project', '算法外包', '算法外包', 5, NULL), ('tag_project', '文本标注', '文本标注', 6, NULL),
    ('tag_project', '自动驾驶', '自动驾驶', 7, NULL), ('tag_project', '短视频', '短视频', 8, NULL),
    ('tag_project', '电商', '电商', 9, NULL), ('tag_project', '医疗影像', '医疗影像', 10, NULL),
    ('tag_project', '中文', '中文', 11, NULL), ('tag_project', '英文', '英文', 12, NULL),
    ('tag_project', '方言', '方言', 13, NULL), ('tag_project', '东南亚语种', '东南亚语种', 14, NULL),
    ('tag_project', '24h 排班', '24h 排班', 15, NULL), ('tag_project', '夜班', '夜班', 16, NULL),
    ('tag_project', '千人级', '千人级', 17, NULL), ('tag_project', '百人级', '百人级', 18, NULL),
    ('tag_project', '自有团队', '自有团队', 19, NULL), ('tag_project', '众包平台', '众包平台', 20, NULL),
    ('tag_project', '保密协议', '保密协议', 21, NULL), ('tag_project', 'ISO 认证', 'ISO 认证', 22, NULL)
) AS v(code, label, val, ord, ext);

-- ---------------------------------------------------------------------
-- 4. 推送渠道 (抓包 channels 四条; 站内消息 type=内置 → 后端禁停用)
-- ---------------------------------------------------------------------
DELETE FROM sys_channel;
INSERT INTO sys_channel (name, type, note, enabled) VALUES
    ('站内消息', '内置', '必发，不可关闭', TRUE),
    ('企业微信', '企微应用', '结算/催收/付款', TRUE),
    ('邮件', 'SMTP', '仅公告', TRUE),
    ('飞书', 'Webhook', '预留', FALSE);

-- ---------------------------------------------------------------------
-- 5. 自定义工作流 (抓包 workflows 八条, nodes 逐字; 只读键, 见契约 §1.3)
-- ---------------------------------------------------------------------
DELETE FROM sys_workflow;
INSERT INTO sys_workflow (code, name, biz, nodes, enabled) VALUES
    ('WF-STL', '结算申请审批', '结算申请', $$[
        {"n":"PM 提交","act":"提交","code":"pm","kind":"业务","role":"项目负责人"},
        {"n":"商务审批","act":"通过 / 驳回","code":"business","kind":"业务","role":"商务"},
        {"n":"供应商确认","act":"确认 / 驳回","code":"supplier","kind":"业务","role":"供应商"},
        {"n":"总经理审批","act":"通过 / 驳回","code":"gm","kind":"业务","role":"总经理"},
        {"n":"财务审批","act":"通过 / 驳回","code":"finance","kind":"财务","role":"财务"},
        {"n":"付款","act":"只读镜像（随结算单同步）","code":"finance","kind":"财务","role":"财务"}
    ]$$::jsonb, TRUE),
    ('WF-BILL', '结算单申请审核', '结算单', $$[
        {"n":"财务发起","act":"发起结算单申请","code":"finance","role":"财务"},
        {"n":"供应商上传确认","act":"上传盖章件与发票后确认","code":"supplier","role":"供应商"},
        {"n":"财务确认","act":"确认 / 驳回","code":"finance","role":"财务"}
    ]$$::jsonb, TRUE),
    ('WF-HAND', '项目交接', '项目交接', $$[
        {"n":"现任 PM 发起","act":"指定新 PM","code":"pm","role":"项目负责人"},
        {"n":"商务确认","act":"通过 / 驳回","code":"business","role":"商务"}
    ]$$::jsonb, TRUE),
    ('WF-INV', '开票申请审批', '开票', $$[
        {"n":"商务发起","act":"提交","code":"business","role":"商务"},
        {"n":"财务复核","act":"通过 / 驳回","code":"finance","role":"财务"}
    ]$$::jsonb, FALSE),
    ('WF-REIM', '报销审批', '报销', $$[
        {"n":"报销人发起","act":"提交（必须上传发票）","code":"employee","role":"员工"},
        {"n":"财务审批","act":"通过（定用途 + 打款备注）/ 驳回","code":"finance","kind":"财务","role":"财务"},
        {"n":"总经理审批","act":"通过（生成付款待办）/ 驳回","code":"gm","role":"总经理"}
    ]$$::jsonb, TRUE),
    ('WF-PAYSLIP', '工资条发送', '工资条', $$[
        {"n":"财务批量发送","act":"按月批量发起 N 个实例","code":"finance","kind":"财务","role":"财务"},
        {"n":"员工确认","act":"通过 / 驳回（备注必填）","code":"employee","role":"员工"}
    ]$$::jsonb, TRUE),
    ('WF-ATT', '考勤月报（两阶段）', '考勤月报', $$[
        {"n":"人事发起员工确认","act":"批量发起 N 个确认实例","code":"hr","role":"人事"},
        {"n":"员工确认","act":"通过 / 驳回（备注必填）","code":"employee","role":"员工"},
        {"n":"人事提交财务","act":"全员通过后提交留档","code":"hr","role":"人事"},
        {"n":"财务审批","act":"通过（月报锁定落档）/ 驳回","code":"finance","kind":"财务","role":"财务"}
    ]$$::jsonb, TRUE),
    ('WF-RDND', '非研发时间审批', '非研发时间', $$[
        {"n":"研发组长发起","act":"提交（多选本组人员 + 起止时间）","code":"pm","role":"项目负责人"},
        {"n":"项目总监审批","act":"通过（扣减研发工时）/ 驳回","code":"pdirector","role":"项目总监"}
    ]$$::jsonb, TRUE);

-- ---------------------------------------------------------------------
-- 5. 系统参数 (sys_config; V1 建表后一直零行、Java 零引用, 本段是它的第一批数据)
--    「结算期望完成日」= 系统配置页·付款时机卡唯一可配项, 与前端 PAY_TIMING.expectedDay 同口径。
--    缺行时服务端回落 15 (ConfigService.DEFAULT_PAY_TIMING_DUE_DAY), 故既有 dev 库不重置也能跑。
-- ---------------------------------------------------------------------
DELETE FROM sys_config WHERE config_key = 'settle.expected_day';
INSERT INTO sys_config (config_name, config_key, config_value, is_system, remark)
VALUES ('结算期望完成日', 'settle.expected_day', '15', TRUE,
        '系统配置页-付款时机卡维护; 结算申请须在该日号前全部完成');

-- ---------------------------------------------------------------------
-- 6. 定时任务 dev 策略 (V260 sys_job; 2026-11-14 定时任务刀)
--   迁移 insert 5 行 enabled=TRUE (生产行为不变); dev 槽默认全关 ——
--   本地开发不该被提醒任务打日志、也不该在多人共用的 dev 库上互相抢跑。
--   要验调度: 系统管理 → 定时任务 tab 一键开启, 或用「立即执行」手动触发。
--   幂等: 按 job_key 定向 UPDATE, seed 重放结果一致。
-- ---------------------------------------------------------------------
UPDATE sys_job SET enabled = FALSE, next_fire_time = NULL;

COMMIT;

-- =====================================================================
-- db/seed/project.sql — 项目域演示数据 (D-proj 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录 (backend-plan 互不干扰规则), 落 db/seed/ 由各
--         D unit 自行装载; 不进自动流程, 不参与 Flyway 版本表。
--   幂等: 先清本域六张表再插, 可反复执行 (换库/重建后一条命令恢复)。
--   数据源: 与前端 src/data/projects.ts 逐行同源 (2026-09-21 抓包 6 档 + [演示] 档),
--           并对齐 docs/api-contracts/projects.md §1 组装规则 (done=base_done+Σ日报 等)。
--   供应商编号口径: parties[].sup = "S-" + 4 位零填充 sup_supplier.id (跨域约定,
--           待 D-sup 接线后单源化); 本文件由此产出 S-0001~S-0004。
--   供应商档: 只做"缺则补插" (WHERE NOT EXISTS), 不 DELETE —— 不碰 D-sup 域数据。
--   装载 (工作库 oa_copy_w4, 契约 §0; RunSql 走 tools/, psql 亦可):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w4 -f db/seed/project.sql
--   注意时区: created_at 是 timestamptz, 显式钉住会话时区 (customer.sql 同款)。
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 全物理清空, 本域表无他域写入方) ----------
DELETE FROM daily_report_log;
DELETE FROM daily_report;
DELETE FROM prj_change_log;
DELETE FROM prj_status_log;
DELETE FROM prj_pricing;
DELETE FROM prj_project;

-- ---------- 供应商档 4 桩 (缺则补, 不删不改; 名称喂留痕 detail) ----------
INSERT INTO sup_supplier (id, name, team_type, category, register_address, registered_capital,
                          founded_on, revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                          person_id_type, person_id_no, person_id_expiry, status)
OVERRIDING SYSTEM VALUE
SELECT 1, '数点科技有限公司', 1, '数据标注', '成都市高新区天晖路 1 号', 100,
       DATE '2020-03-01', 30, 6, TRUE, TRUE, '居民身份证', '510104199001011234', DATE '2030-12-31', 0
WHERE NOT EXISTS (SELECT 1 FROM sup_supplier WHERE id = 1);
INSERT INTO sup_supplier (id, name, team_type, category, register_address, registered_capital,
                          founded_on, revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                          person_id_type, person_id_no, person_id_expiry, status)
OVERRIDING SYSTEM VALUE
SELECT 2, '成都云标数据服务有限公司', 1, '数据采集', '成都市天府大道 88 号', 500,
       DATE '2018-06-01', 45, 6, TRUE, TRUE, '居民身份证', '510104199202022345', DATE '2030-12-31', 0
WHERE NOT EXISTS (SELECT 1 FROM sup_supplier WHERE id = 2);
INSERT INTO sup_supplier (id, name, team_type, category, register_address, registered_capital,
                          founded_on, revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                          person_id_type, person_id_no, person_id_expiry, status)
OVERRIDING SYSTEM VALUE
SELECT 3, 'kasim标注工作室', 2, '个人团队', '西安市雁塔区', 10,
       DATE '2022-01-01', 20, 1, FALSE, TRUE, '居民身份证', '610113199505053456', DATE '2030-12-31', 0
WHERE NOT EXISTS (SELECT 1 FROM sup_supplier WHERE id = 3);
INSERT INTO sup_supplier (id, name, team_type, category, register_address, registered_capital,
                          founded_on, revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                          person_id_type, person_id_no, person_id_expiry, status)
OVERRIDING SYSTEM VALUE
SELECT 4, '北京众智标注科技有限公司', 1, '数据标注', '北京市海淀区上地信息路 2 号', 200,
       DATE '2019-09-01', 35, 6, TRUE, TRUE, '居民身份证', '110108199303034567', DATE '2030-12-31', 0
WHERE NOT EXISTS (SELECT 1 FROM sup_supplier WHERE id = 4);

-- ---------- 项目主档 8 档 (id 固定; status: 0试标 1执行 2验收 3对账 4开票 5收款 6终止) ----------
-- pms/biz_owners/assistants JSONB + biz_owner 首位兼容格 (V33), V178 起库层 CHECK 必填 ——
-- 负责人用 seed 用户昵称 (1=管理员 2=沈枭雄), 且项目商务 ∈ 所属客户商务池 (customer.sql);
-- 档 4 原为抓包 CUSTOMER_DANGLING 实况 (customer_id NULL), V178 钉死「项目必属客户」后挂字节
INSERT INTO prj_project (id, code, name, start_on, end_on, acceptance_stages, tags, accuracy, status,
                         customer_id, pm, pms, biz_owners, biz_owner, assistants,
                         insider_count, members, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'PMU446KKY', '声谷·智能标注一期', DATE '2026-09-10', NULL, '[]'::jsonb, '[]'::jsonb, 98, 1,
   1, '沈枭雄', '["沈枭雄"]'::jsonb, '["沈枭雄"]'::jsonb, '沈枭雄', '[]'::jsonb,
   4, '[]'::jsonb, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (2, 'PMU44QY45', '声谷·质检标注二期', DATE '2026-09-12', NULL, '[]'::jsonb, '[]'::jsonb, 97, 1,
   1, '管理员', '["管理员"]'::jsonb, '["沈枭雄"]'::jsonb, '沈枭雄', '[]'::jsonb,
   3, '[]'::jsonb, 1, '2026-09-16 21:21:54', '2026-09-16 21:21:54', false),
  (3, 'PMU4WH0QV', '视频标注', DATE '2026-09-12', NULL, '[]'::jsonb, '[]'::jsonb, 95, 0,
   2, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb,
   20, '[]'::jsonb, 1, '2026-09-17 10:15:58', '2026-09-17 10:15:58', false),
  (4, 'PMU4WIUUS', '视频描述', DATE '2026-09-19', DATE '2026-11-19', '[]'::jsonb, '[]'::jsonb, 98, 1,
   2, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb,
   10, '[]'::jsonb, 1, '2026-09-17 10:18:34', '2026-09-17 10:18:34', false),
  (5, 'project-20260806-1', '213123', DATE '2026-08-06', DATE '2026-09-18',
   '["数据采集","数据清洗"]'::jsonb, '[]'::jsonb, NULL, 0,
   1, '沈枭雄', '["沈枭雄"]'::jsonb, '["沈枭雄"]'::jsonb, '沈枭雄', '[]'::jsonb,
   0, '["赵一凡"]'::jsonb, 1, '2026-08-06 19:26:15', '2026-08-06 19:26:15', false),
  (6, 'PMU74GR6C', 'A', DATE '2026-08-01', DATE '2026-08-31', '[]'::jsonb, '[]'::jsonb, 89, 0,
   1, '管理员', '["管理员"]'::jsonb, '["沈枭雄"]'::jsonb, '沈枭雄', '[]'::jsonb,
   10, '["管理员"]'::jsonb, 1, '2026-09-18 23:32:38', '2026-09-18 23:32:38', false),
  (7, 'PRJ-D101', '[演示]快手·短视频内容审核三期', DATE '2026-07-01', DATE '2026-12-31',
   '["标注","质检"]'::jsonb, '["短视频","24h 排班"]'::jsonb, 96, 1,
   101, '沈枭雄', '["沈枭雄"]'::jsonb, '["沈枭雄"]'::jsonb, '沈枭雄', '[]'::jsonb,
   12, '["孙晓","周敏"]'::jsonb, 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (8, 'PRJ-D107', '[演示]星辰教育·题库清洗二期', DATE '2026-09-01', NULL,
   '["数据清洗"]'::jsonb, '[]'::jsonb, 95, 6,
   106, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', '[]'::jsonb,
   2, '[]'::jsonb, 1, '2026-09-01 09:00:00', '2026-09-15 16:00:00', false);

SELECT setval(pg_get_serial_sequence('prj_project', 'id'), 1000, false);

-- ---------- 计价行: 客户侧 (supplier_id NULL → bootstrap pricing) ----------
INSERT INTO prj_pricing (id, project_id, supplier_id, data_type, unit, stage, ar_price, ap_price,
                         est_qty, done_qty, supplier_headcount, sort_no, ranges, base_done,
                         created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (11, 1, NULL, '语音转写',     '条', '标注', NULL, NULL, 0, 0, 0, 0, '[]'::jsonb, 0, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (12, 1, NULL, '短视频分类',   '条', '标注', NULL, NULL, 0, 0, 0, 1, '[]'::jsonb, 0, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (13, 1, NULL, '文本情感',     '条', '标注', NULL, NULL, 0, 0, 0, 2, '[]'::jsonb, 0, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (14, 1, NULL, '商品图像框选', '张', '标注', NULL, NULL, 0, 0, 0, 3, '[]'::jsonb, 0, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (15, 1, NULL, '关键帧抽取',   '帧', '标注', NULL, NULL, 0, 0, 0, 4, '[]'::jsonb, 0, 1, '2026-09-16 21:06:04', '2026-09-16 21:06:04', false),
  (51, 5, NULL, '关键帧抽取',   '帧', '数据采集', 3.6, 2.1, 222, 0, 12, 0, '[]'::jsonb, 0, 1, '2026-08-06 19:26:15', '2026-08-06 19:26:15', false),
  (61, 6, NULL, '文本情感',     '张', '',  NULL, NULL, 0, 0, 0, 0, '[]'::jsonb, 0, 1, '2026-09-18 23:32:38', '2026-09-18 23:32:38', false),
  (62, 6, NULL, '短视频分类',   '条', '',  NULL, NULL, 0, 0, 0, 1, '[]'::jsonb, 0, 1, '2026-09-18 23:32:38', '2026-09-18 23:32:38', false),
  (63, 6, NULL, '短视频分类',   '条', '',  NULL, NULL, 0, 0, 0, 2, '[]'::jsonb, 0, 1, '2026-09-18 23:32:38', '2026-09-18 23:32:38', false),
  (64, 6, NULL, '短视频分类',   '条', '',  NULL, NULL, 0, 0, 0, 3, '[]'::jsonb, 0, 1, '2026-09-18 23:32:38', '2026-09-18 23:32:38', false),
  (71, 7, NULL, '内容审核',     '条', '标注', 1.5, 0.9, 250000, 186000, 25, 0, '[]'::jsonb, 0, 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (72, 7, NULL, '违规归类',     '条', '质检', NULL, 1.2, 60000, 42000, 8, 1, '[]'::jsonb, 0, 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (81, 8, NULL, '题库清洗',     '条', '数据清洗', 2.5, NULL, 8000, 0, 4, 0, '[]'::jsonb, 0, 1, '2026-09-01 09:00:00', '2026-09-01 09:00:00', false);

-- ---------- 计价行: 供应商侧 (supplier_id → bootstrap parties 分组; ranges 时间线) ----------
-- 档 1: 三供应商多档 (S-0001 数点 2 条目含多区间 / S-0002 成都云标 legacy 单一价 / S-0003 kasim ap NULL 价未定)
INSERT INTO prj_pricing (id, project_id, supplier_id, data_type, unit, stage, ar_price, ap_price,
                         est_qty, done_qty, supplier_headcount, sort_no, ranges, base_done,
                         created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (21, 1, 1, '短视频分类', '条', '标注', NULL, 5,
   0, 0, 20, 0,
   '[{"ap":5,"ar":null,"from":"2026-01-01","to":"2099-12-31","note":"存量迁移：按迁移前的现行价建默认区间"}]'::jsonb,
   0, 1, '2026-09-17 10:44:37', '2026-09-17 10:44:37', false),
  (22, 1, 1, '语音转写', '条', '标注', NULL, 8,
   0, 0, 15, 1,
   '[{"ap":7,"ar":null,"from":"2026-08-01","to":"2026-08-31","note":"项目启动价"},{"ap":8,"ar":null,"from":"2026-09-01","to":"2099-12-31","note":"2026-09 调价"}]'::jsonb,
   0, 1, '2026-09-21 10:33:10', '2026-09-21 10:33:10', false),
  (23, 1, 2, '语音转写', '条', '标注', NULL, 10,
   0, 0, 12, 2, '[]'::jsonb, 0, 1, '2026-09-21 10:33:10', '2026-09-21 10:33:10', false),
  (24, 1, 3, '语音转写', '条', '标注', NULL, NULL,
   0, 0, 5, 3, '[]'::jsonb, 0, 1, '2026-09-21 11:46:30', '2026-09-21 11:46:30', false),
  (52, 5, 1, '关键帧抽取', '帧', '数据采集', NULL, 2.1,
   0, 0, 8, 0,
   '[{"ap":2.1,"ar":null,"from":"2026-08-06","to":"2099-12-31","note":"新增供应商时建立的起始区间"}]'::jsonb,
   0, 1, '2026-08-06 19:26:54', '2026-08-06 19:26:54', false),
  (65, 6, 1, '文本情感', '张', '', NULL, NULL,
   0, 0, 0, 0, '[]'::jsonb, 0, 1, '2026-09-21 18:22:00', '2026-09-21 18:22:00', false),
  (73, 7, 1, '内容审核', '条', '标注', NULL, 0.9,
   0, 0, 25, 0,
   '[{"ap":0.8,"ar":null,"from":"2026-07-01","to":"2026-08-31","note":"项目启动价"},{"ap":0.9,"ar":null,"from":"2026-09-01","to":"2099-12-31","note":"2026 年 Q3 调价"}]'::jsonb,
   180000, 1, '2026-07-05 09:18:00', '2026-09-01 10:12:00', false),
  (74, 7, 2, '违规归类', '条', '质检', NULL, 1.2,
   0, 0, 8, 1,
   '[{"ap":1.0,"ar":null,"from":"2026-07-01","to":"2026-08-31","note":"项目启动价"},{"ap":1.2,"ar":null,"from":"2026-09-01","to":"2099-12-31","note":"2026 年 Q3 调价"}]'::jsonb,
   42000, 1, '2026-07-05 09:20:00', '2026-09-01 10:10:00', false),
  (82, 8, 4, '题库清洗', '条', '数据清洗', NULL, 1.1,
   0, 0, 4, 0,
   '[{"ap":1.1,"ar":null,"from":"2026-09-01","to":"2099-12-31","note":"新增供应商时建立的起始区间"}]'::jsonb,
   0, 1, '2026-09-01 09:30:00', '2026-09-01 09:30:00', false);

SELECT setval(pg_get_serial_sequence('prj_pricing', 'id'), 1000, false);

-- ---------- 日报 (档 7 / S-0001): done 现算 = base_done 180000 + 3000 + 3000 = 186000 ----------
INSERT INTO daily_report (id, project_id, supplier_id, report_date, qty, people, by_name,
                          created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 7, 1, DATE '2026-09-06',
   '{"quality":97,"items":[{"type":"内容审核","unit":"条","qty":3000}]}'::jsonb,
   '{"标注":10}'::jsonb, '王磊', 1, '2026-09-06 18:30:00', '2026-09-06 18:30:00', false),
  (2, 7, 1, DATE '2026-09-05',
   '{"quality":98,"items":[{"type":"内容审核","unit":"条","qty":3000}]}'::jsonb,
   '{"标注":10}'::jsonb, '王磊', 1, '2026-09-05 18:30:00', '2026-09-05 18:30:00', false);

SELECT setval(pg_get_serial_sequence('daily_report', 'id'), 1000, false);

INSERT INTO daily_report_log (id, report_id, action, detail, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, '填写日报', '数点科技有限公司：2026-09-06 日产量 3000', '沈枭雄', 1, '2026-09-06 18:30:00'),
  (2, 2, '填写日报', '数点科技有限公司：2026-09-05 日产量 3000', '沈枭雄', 1, '2026-09-05 18:30:00');

SELECT setval(pg_get_serial_sequence('daily_report_log', 'id'), 1000, false);

-- ---------- 状态留痕 (推进/终止; append-only) ----------
INSERT INTO prj_status_log (id, project_id, old_status, new_status, reason, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, 0, 1, NULL, 2, '2026-09-16 21:10:18'),
  (2, 2, 0, 1, NULL, 1, '2026-09-21 16:58:43'),
  (3, 4, 0, 1, NULL, 2, '2026-09-17 10:18:34'),
  (4, 7, 0, 1, NULL, 1, '2026-07-05 09:00:00'),
  (5, 8, 1, 6, '客户预算削减，项目暂停', 1, '2026-09-15 16:00:00');

SELECT setval(pg_get_serial_sequence('prj_status_log', 'id'), 1000, false);

-- ---------- 操作留痕 (logs 全量投影; 价格类 action 同时进 pricingLogs; 催办进 urges) ----------
-- 读侧按 created_at/id 正序输出; created_by 对应 sys_user: 1=管理员 2=沈枭雄 (V4 RBAC 种子)
INSERT INTO prj_change_log (id, project_id, field_key, old_value, new_value, action, target, detail,
                            created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1,  1, NULL, NULL, NULL, '状态推进', NULL, '试标中 → 执行中（试标通过）', 2, '2026-09-16 21:10:18'),
  (2,  1, NULL, NULL, NULL, '新增供应商', NULL, '数点科技有限公司：短视频分类 · 条 · 标注 @5', 1, '2026-09-17 10:44:37'),
  (3,  1, NULL, NULL, NULL, '新增供应商', NULL, '成都云标数据服务有限公司：语音转写 · 条 · 标注 @10', 1, '2026-09-21 10:33:10'),
  (4,  1, NULL, NULL, NULL, '新增供应商', NULL, 'kasim标注工作室：语音转写 · 条 · 标注 @待定', 1, '2026-09-21 11:46:30'),
  (5,  2, NULL, NULL, NULL, '状态推进', NULL, '试标中 → 执行中（试标通过）', 1, '2026-09-21 16:58:43'),
  (6,  4, NULL, NULL, NULL, '状态推进', NULL, '试标中 → 执行中（试标通过）', 2, '2026-09-17 10:18:34'),
  (7,  5, NULL, NULL, NULL, '创建项目', NULL, '创建并配置计价', 1, '2026-08-06 19:26:15'),
  (8,  5, NULL, NULL, NULL, '维护项目信息', NULL, '计价配置：0 行 → 1 行（含单价 / 预估量调整）', 1, '2026-08-06 19:26:54'),
  (9,  5, NULL, NULL, NULL, '新增供应商', NULL, '数点科技有限公司：关键帧抽取 · 帧 · 数据采集 @2.1', 1, '2026-08-06 19:26:54'),
  (10, 5, NULL, NULL, '关键帧抽取 · 帧 · 数据采集', '新增供应商价格条目', '数点科技有限公司', NULL, 1, '2026-08-06 19:26:54'),
  (11, 6, NULL, NULL, NULL, '维护项目信息', NULL, '计价配置：0 行 → 1 行（含单价 / 预估量调整）', 1, '2026-09-21 11:57:23'),
  (12, 6, NULL, NULL, NULL, '维护项目信息', NULL, '计价配置：1 行 → 2 行（含单价 / 预估量调整）', 1, '2026-09-21 17:59:01'),
  (13, 6, NULL, NULL, NULL, '维护项目信息', NULL, '计价配置：2 行 → 3 行（含单价 / 预估量调整）', 1, '2026-09-21 18:11:06'),
  (14, 6, NULL, NULL, NULL, '维护项目信息', NULL, '计价配置：3 行 → 4 行（含单价 / 预估量调整）', 1, '2026-09-21 18:22:00'),
  (15, 6, NULL, NULL, NULL, '新增供应商', NULL, '数点科技有限公司：文本情感 · 张 · - @待定', 1, '2026-09-21 18:22:00'),
  (16, 7, NULL, NULL, NULL, '创建项目', NULL, '创建并配置计价', 1, '2026-07-01 10:00:00'),
  (17, 7, NULL, NULL, NULL, '状态推进', NULL, '试标中 → 执行中（试标通过）', 1, '2026-07-05 09:00:00'),
  (18, 7, NULL, NULL, NULL, '新增供应商', NULL, '数点科技有限公司：内容审核 · 条 · 标注 @0.8', 1, '2026-07-05 09:18:00'),
  (19, 7, NULL, NULL, '内容审核 · 条 · 标注', '新增供应商价格条目', '数点科技有限公司', NULL, 1, '2026-07-05 09:18:00'),
  (20, 7, NULL, NULL, NULL, '新增供应商', NULL, '成都云标数据服务有限公司：违规归类 · 条 · 质检 @1.0', 1, '2026-07-05 09:20:00'),
  (21, 7, NULL, NULL, '违规归类 · 条 · 质检', '新增供应商价格条目', '成都云标数据服务有限公司', NULL, 1, '2026-07-05 09:20:00'),
  (22, 7, NULL, NULL, '违规归类 · 条 · 质检 · 2026-09-01 ~ 2099-12-31 @1.2', '新增价格区间', '成都云标数据服务有限公司', NULL, 1, '2026-09-01 10:10:00'),
  (23, 7, NULL, NULL, '内容审核 · 条 · 标注 · 2026-09-01 ~ 2099-12-31 @0.9', '新增价格区间', '数点科技有限公司', NULL, 1, '2026-09-01 10:12:00'),
  (24, 7, NULL, NULL, NULL, '催办', 'S-0001', '向 数点科技有限公司 催办待办事项', 1, '2026-09-10 09:30:00'),
  (25, 7, NULL, NULL, NULL, '催办', 'S-0002', '向 成都云标数据服务有限公司 催办待办事项', 1, '2026-09-12 14:00:00'),
  (26, 8, NULL, NULL, NULL, '创建项目', NULL, '创建', 1, '2026-09-01 09:00:00'),
  (27, 8, NULL, NULL, NULL, '终止项目', NULL, '执行中 → 已终止（客户预算削减，项目暂停）', 1, '2026-09-15 16:00:00');

SELECT setval(pg_get_serial_sequence('prj_change_log', 'id'), 1000, false);

COMMIT;

-- 校验 (期望: projects=8 / pricing=22(13 客户侧+9 供应商侧) / daily=2 / daily_logs=2 /
--       status_log=5 / change_log=27, 其中 urges 2 条、价格类 5 条)
SELECT (SELECT count(*) FROM prj_project)      AS projects,
       (SELECT count(*) FROM prj_pricing)      AS pricing,
       (SELECT count(*) FROM daily_report)     AS daily,
       (SELECT count(*) FROM daily_report_log) AS daily_logs,
       (SELECT count(*) FROM prj_status_log)   AS status_log,
       (SELECT count(*) FROM prj_change_log)   AS change_log;

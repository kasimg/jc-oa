-- =====================================================================
-- db/seed/ar.sql — 收款与开票域演示数据 (D-ar 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域表 (先子表后主表) 再 INSERT, 可反复执行; identity 表
--         显式 id 一律 OVERRIDING SYSTEM VALUE (D-proj/D-sup 坑; VALUES 形式
--         在列清单后、INSERT…SELECT 形式同样在列清单后)。
--   数据源: 与前端 src/data/receivables.ts / invoices.ts 逐行同源 ——
--         应收 6 笔 = 4 原站快照 (AR-2607-01/02/03, AR-2608-01, 客户/项目已重映射
--         本仓档案) + 2 演示 (AR-2609-01 已录入带催收 / AR-2609-02 整理中可走
--         录入完成)。前端 mock 另有 2 行原站测试垃圾档 (customer='1' 悬空) 与
--         4 行挂 C105/C103 的演示档未收 —— 契约 §4 定「6 笔 (4 快照 + 2 演示)」,
--         垃圾档外键悬空不可落库, 收录口径以契约为准 (实现报告已注明)。
--         发票 19 张 = 销项 17 (11 原站快照 + 6 幽灵票 —— 原站开票汇总表独有、
--         明细不可见的历史票, 本仓全量入台账, AGENTS D-ar 条自洽偏离) + 进项 2
--         (AP 侧面板同源, 契约 §4「17 张」为销项口径)。
--   前置: db/seed/project.sql → db/seed/customer.sql → 本文件
--         (PRJ-D102~D105 项目档 project.sql 未收录, 由本文件末段补种 ——
--          NOT EXISTS 幂等守卫, 不进 DELETE 段; D105 是「已对账」态,
--          供 8097 联调走 invoice-launch 三写正例)。
--   settleFiles 附件载体: fin_receivable 无该列 (V16/V17/V31 实读确认), 走
--         sys_field_data (biz_object='fin_receivable', 契约 §5-C1); seed 全空
--         (前端 mock 6 笔 settleFiles 均 []), 联调经 /api/ar/upload-settle 产生。
--   注意时区: created_at 是 timestamptz, 显式钉住会话时区 (照 customer.sql 惯例)。
--   装载 (工作库 oa_copy_w7, 契约 §0):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w7 -f db/seed/ar.sql
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 附件载体一并重建) ----------
DELETE FROM fin_ar_log;
DELETE FROM fin_ar_dunning;
DELETE FROM fin_receivable;
DELETE FROM fin_invoice_log;
DELETE FROM fin_invoice;
DELETE FROM fin_cust_map_log;
DELETE FROM fin_cust_map;
DELETE FROM sys_field_data WHERE biz_object = 'fin_receivable';

-- ---------- 演示项目档补种 (project.sql 未收录的 D102~D105; 幂等 NOT EXISTS 守卫) ----------
-- 状态映射 (V10/V31): 0 试标中 1 执行中 2 已验收 3 已对账 4 已开票 5 已收款 6 已终止;
-- 数据照前端 src/data/projects.ts 演示档 (D105 已对账 = 开票三写正例闸口档)。
-- 负责人三列 (V178 闸): pms=[pm], 项目商务=所属客户商务池首位 (customer.sql 演示档:
--   102 达佳/104 小马=管理员, 103 B站/105 中启=沈枭雄; PRJ-0016 口径)。
INSERT INTO prj_project (id, code, name, start_on, end_on, accuracy, status,
                         customer_id, pm, pms, biz_owners, biz_owner, assistants,
                         insider_count, members, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE
SELECT id, code, name, start_on::date, end_on::date, accuracy::numeric, status::smallint,
       customer_id, pm, pms::jsonb, biz_owners::jsonb, biz_owner, '[]'::jsonb,
       insider_count, members::jsonb, created_by,
       created_at::timestamptz, updated_at::timestamptz, deleted
FROM (VALUES
  (11, 'PRJ-D102', '[演示]达佳·直播切片标注一期', '2026-09-01', '2026-11-30', 95, 0,
   102, '白慧娟', '["白慧娟"]', '["管理员"]', '管理员', 6, '["林川"]', 1, '2026-09-01 09:20:00', '2026-09-01 09:20:00', false),
  (12, 'PRJ-D103', '[演示]哔哩哔哩·游戏动作采集', '2026-04-10', '2026-08-31', 98, 5,
   103, '赵一凡', '["赵一凡"]', '["沈枭雄"]', '沈枭雄', 4, '["赵一凡"]', 1, '2026-04-10 14:00:00', '2026-04-10 14:00:00', false),
  (13, 'PRJ-D104', '[演示]小马智行·点云预标注', '2026-08-15', '2027-02-28', 97, 1,
   104, '沈枭雄', '["沈枭雄"]', '["管理员"]', '管理员', 18, '["孙晓"]', 1, '2026-08-15 11:30:00', '2026-08-15 11:30:00', false),
  (14, 'PRJ-D105', '[演示]中启金融·客服录音转写', '2026-03-01', '2026-06-30', 94, 3,
   105, '白慧娟', '["白慧娟"]', '["沈枭雄"]', '沈枭雄', 5, '["周敏"]', 1, '2026-03-01 10:00:00', '2026-03-01 10:00:00', false)
) AS v(id, code, name, start_on, end_on, accuracy, status,
       customer_id, pm, pms, biz_owners, biz_owner, insider_count, members, created_by, created_at, updated_at, deleted)
WHERE NOT EXISTS (SELECT 1 FROM prj_project p WHERE p.code = v.code AND NOT p.deleted);

-- ---------- 应收 6 笔 (state: 0 整理中 1 已录入 2 已回款; logs/dunLogs 随后插入) ----------
INSERT INTO fin_receivable (id, code, customer_id, customer_name, project_id, project_name,
                            invoice_no, amount, status, due_on, received_on, remark,
                            created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'AR-2607-01', 101, '[演示]快手科技(北京)有限公司', 7, '[演示]快手·短视频内容审核三期',
   '25********01', 412000, 2, DATE '2026-08-08', DATE '2026-08-05', 'C 刷新后重写-1788359794680',
   1, '2026-07-08 10:12:00', '2026-08-05 14:20:00', false),
  (2, 'AR-2607-02', 102, '[演示]北京达佳互联信息技术有限公司', 11, '[演示]达佳·直播切片标注一期',
   '25********02', 236000, 1, DATE '2026-08-12', NULL, NULL,
   1, '2026-07-12 09:30:00', '2026-07-25 10:00:00', false),
  (3, 'AR-2607-03', 103, '[演示]上海哔哩哔哩科技有限公司', 12, '[演示]哔哩哔哩·游戏动作采集',
   '25********04', 186000, 1, DATE '2026-07-25', NULL, NULL,
   1, '2026-07-22 16:00:00', '2026-07-22 16:00:00', false),
  (4, 'AR-2608-01', 104, '[演示]小马智行(北京)科技有限公司', 13, '[演示]小马智行·点云预标注',
   '25********05', 540000, 0, DATE '2026-08-30', NULL, NULL,
   1, '2026-06-30 11:00:00', '2026-06-30 11:00:00', false),
  (5, 'AR-2609-01', 101, '[演示]快手科技(北京)有限公司', 7, '[演示]快手·短视频内容审核三期',
   NULL, 286000, 1, DATE '2026-10-20', NULL, NULL,
   1, '2026-09-01 09:00:00', '2026-09-01 09:00:00', false),
  (6, 'AR-2609-02', 102, '[演示]北京达佳互联信息技术有限公司', 11, '[演示]达佳·直播切片标注一期',
   NULL, 78000, 0, DATE '2026-11-10', NULL, NULL,
   1, '2026-09-02 14:00:00', '2026-09-02 14:00:00', false);

SELECT setval(pg_get_serial_sequence('fin_receivable', 'id'), 100, false);

-- ---------- 应收留痕 (act 文案照前端 mock 逐字; created_at 定序 = 前端数组序) ----------
-- action: CREATE 手动录入 / INVOICE 开票生成 / RECEIVE 确认收款 / ENTRY_DONE 录入完成;
--         mock 里的叙述型留痕 (谈定账期/商务整理) 值域外无 CHECK, 落 NOTE。
INSERT INTO fin_ar_log (id, receivable_id, action, detail, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, 'INVOICE', '开票并生成待收款', '管理员', 1, '2026-07-08 10:12:00'),
  (2, 1, 'RECEIVE', '确认收款到账',   '沈枭雄', 1, '2026-08-05 14:20:00'),
  (3, 2, 'INVOICE', '开票并生成待收款', '管理员', 1, '2026-07-12 09:30:00'),
  (4, 2, 'NOTE',    '谈定账期, 补约定回款日 2026-08-12', '白慧娟', 1, '2026-07-25 10:00:00'),
  (5, 3, 'INVOICE', '开票并生成待收款', '管理员', 1, '2026-07-22 16:00:00'),
  (6, 4, 'INVOICE', '开票并生成待收款', '管理员', 1, '2026-06-30 11:00:00'),
  (7, 5, 'INVOICE', '开票并生成待收款', '管理员', 1, '2026-09-01 09:00:00'),
  (8, 6, 'NOTE',    '商务整理结算口径', '白慧娟', 1, '2026-09-02 14:00:00');

SELECT setval(pg_get_serial_sequence('fin_ar_log', 'id'), 100, false);

-- ---------- 催收留痕 (method: 1 电话 2 邮件 3 企微 4 上门; way 文案照 mock「企业微信」) ----------
INSERT INTO fin_ar_dunning (id, receivable_id, method, content, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 2, 1, '财务走款中, 答应 8 月底付',   '白慧娟', 1, '2026-08-20 11:05:00'),
  (2, 2, 2, '催款函已发, 等采购部回签',     '白慧娟', 1, '2026-09-05 15:40:00'),
  (3, 3, 1, '说验收单在走流程',             '赵一凡', 1, '2026-08-01 10:20:00'),
  (4, 3, 3, '承诺 8 月内安排',              '赵一凡', 1, '2026-08-15 14:10:00'),
  (5, 3, 4, '当面确认 9 月中旬付款',        '赵一凡', 1, '2026-09-02 09:50:00'),
  (6, 5, 1, '客户确认按 10-20 账期走款',    '沈枭雄', 1, '2026-09-15 10:30:00');

SELECT setval(pg_get_serial_sequence('fin_ar_dunning', 'id'), 100, false);

-- ---------- 发票 19 张 (direction: 1 销项 2 进项; tax 存小数, 读侧出 `6%` 字面量;
--            deduct: 1 全额抵扣 2 不抵扣 3 待认证; pay: 0 未收款 1 已收款 2 红冲) ----------
INSERT INTO fin_invoice (id, invoice_no, direction, invoice_type, issued_on, amount_incl,
                         tax_rate, deduct_type, pay_state, customer_id, project_id, supplier_id,
                         created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  -- 销项: 原站快照 11 张 (C001→C101 快手 / C002→C102 达佳 / C003→C103 B站 / C004→C104 小马智行)
  (1,  '25********01', 1, '专票', DATE '2026-07-08', 412000,  0.06, 1, 1, 101, 7,  NULL, 1, '2026-07-08 10:12:00', '2026-07-08 10:12:00', false),
  (2,  '25********02', 1, '专票', DATE '2026-07-12', 268000,  0.06, 1, 0, 102, 11, NULL, 1, '2026-07-12 09:30:00', '2026-07-12 09:30:00', false),
  (3,  '25********03', 1, '专票', DATE '2026-07-20', -32000,  0.06, 1, 2, 102, 11, NULL, 1, '2026-07-20 10:00:00', '2026-07-20 10:00:00', false),
  (4,  '25********04', 1, '普票', DATE '2026-07-22', 186000,  0.06, 2, 0, 103, 12, NULL, 1, '2026-07-22 16:00:00', '2026-07-22 16:00:00', false),
  (5,  '25********05', 1, '专票', DATE '2026-06-30', 540000,  0.06, 1, 1, 104, 13, NULL, 1, '2026-06-30 11:00:00', '2026-06-30 11:00:00', false),
  (6,  '25********06', 1, '专票', DATE '2026-06-28', 310000,  0.06, 1, 1, 101, 7,  NULL, 1, '2026-06-28 10:00:00', '2026-06-28 10:00:00', false),
  (7,  '25********07', 1, '专票', DATE '2026-06-15', 240000,  0.06, 1, 1, 102, 11, NULL, 1, '2026-06-15 10:00:00', '2026-06-15 10:00:00', false),
  (8,  '25********08', 1, '专票', DATE '2026-05-30', 260000,  0.06, 1, 1, 101, 7,  NULL, 1, '2026-05-30 10:00:00', '2026-05-30 10:00:00', false),
  (9,  '25********09', 1, '普票', DATE '2026-05-20', 120000,  0.06, 2, 1, 103, 12, NULL, 1, '2026-05-20 10:00:00', '2026-05-20 10:00:00', false),
  (10, '25********10', 1, '专票', DATE '2026-04-25', 180000,  0.06, 1, 1, 102, 11, NULL, 1, '2026-04-25 10:00:00', '2026-04-25 10:00:00', false),
  (11, '25********11', 1, '专票', DATE '2026-03-18', 180000,  0.06, 1, 1, 101, 7,  NULL, 1, '2026-03-18 10:00:00', '2026-03-18 10:00:00', false),
  -- 幽灵票 6 张: 原站开票汇总表独有 (明细不可见), 本仓全量入台账 (AGENTS D-ar 自洽偏离)
  (12, '25********12', 1, '专票', DATE '2026-01-18', 120000,  0.06, 1, 1, 102, 11, NULL, 1, '2026-01-18 10:00:00', '2026-01-18 10:00:00', false),
  (13, '25********13', 1, '专票', DATE '2026-02-14', 140000,  0.06, 1, 1, 102, 11, NULL, 1, '2026-02-14 10:00:00', '2026-02-14 10:00:00', false),
  (14, '25********14', 1, '专票', DATE '2026-04-12', 220000,  0.06, 1, 1, 101, 7,  NULL, 1, '2026-04-12 10:00:00', '2026-04-12 10:00:00', false),
  (15, '25********15', 1, '专票', DATE '2026-04-08', 90000,   0.06, 1, 1, 103, 12, NULL, 1, '2026-04-08 10:00:00', '2026-04-08 10:00:00', false),
  (16, '25********16', 1, '专票', DATE '2026-05-11', 210000,  0.06, 1, 1, 102, 11, NULL, 1, '2026-05-11 10:00:00', '2026-05-11 10:00:00', false),
  (17, '25********17', 1, '专票', DATE '2026-06-09', 150000,  0.06, 1, 1, 103, 12, NULL, 1, '2026-06-09 10:00:00', '2026-06-09 10:00:00', false),
  -- 进项 2 张 (AP 侧, 自 settles.ts INPUT_INVOICES 迁入; customer 存销方供应商 sup_supplier.id)
  (18, 'JX*******21', 2, '专票', DATE '2026-07-16', 231000, 0.06, 1, 1, NULL, 7,  1, 1, '2026-07-16 10:00:00', '2026-07-16 10:00:00', false),
  (19, 'JX*******22', 2, '专票', DATE '2026-07-18', 88000,  0.06, 3, 1, NULL, 11, 2, 1, '2026-07-18 10:00:00', '2026-07-18 10:00:00', false);

SELECT setval(pg_get_serial_sequence('fin_invoice', 'id'), 100, false);

-- ---------- 客户名称映射 4 条 (pdf 照前端 CUST_MAP 全称逐字, 含全角括号;
--            customer_name 快照取主档 short_name, 汇总名由前端现算) ----------
INSERT INTO fin_cust_map (id, pdf_name, customer_id, customer_name, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, '北京快手科技有限公司',               101, '快手',     1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (2, '北京达佳互联信息技术有限公司',       102, '达佳互联', 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (3, '上海哔哩哔哩科技有限公司',           103, '哔哩哔哩', 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false),
  (4, '小马智行（北京）科技有限公司',       104, '小马智行', 1, '2026-07-01 10:00:00', '2026-07-01 10:00:00', false);

SELECT setval(pg_get_serial_sequence('fin_cust_map', 'id'), 100, false);

COMMIT;

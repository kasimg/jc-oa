-- =====================================================================
-- db/seed/fin.sql — 财务只读计算域演示数据 (D-fin 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域表 (先子表后主表) 再 INSERT, 可反复执行; identity 表
--         显式 id 一律 OVERRIDING SYSTEM VALUE (D-proj/D-sup 坑); sys_field_data
--         载体行用自然 identity 防撞他域行 (settle.sql 惯例), DELETE 按 biz_object 圈定。
--   数据源: 与前端 src/data/banks.ts / costledger.ts / coaccts.ts 同源 —
--         bankAccounts 7 户 = 前端 BANK_ACCOUNTS 快照照抄 (id 1..7 → BA-01..07,
--         monthIn/monthOut/rule 无 schema 列, 走 sys_field_data 载体, 契约 §1);
--         bankFlows 15 条 = 前端 BANK_FLOWS 快照照抄 (全支出/全待核销, 合计
--         2,723,020 与原站统计卡一致; src=1 无单据补认, BF-011 corrected),
--         bank_flow_match 不种 (原站 flowMatches=0, 核销态由 live 关系现算恒待核销);
--         bankRules 7 条 = 前端 PARSE_RULES 照抄 (E4 写动作上线后才有读源; 原站 bankRules=7
--         / bankBatches=0, 批次不种由页面导入现生成),
--         costs 40 条 = 契约 §5-B 自洽子集: 工资 E1-1×9 (source=5 扩展值域,
--         照前端 PAYROLL_PAYMENTS) + 结算 E2-4×2 (source=1, 照 settle.sql 两张
--         已付结算单 SB-2606-S002 165000@2026-07 / SB-2607-S001 214800@2026-08)
--         + 报销 E2-2×1 (source=2, 照 reim.sql 已付款档 BXMU2K8FDR 460@2026-09)
--         + 补认段 (source=3, 照前端 SUPP_COST_ENTRIES, E4-1/E9 两节点不收 ——
--         零金额第一层节点在成本汇总表本就不出现, 契约 §5-B 既定偏离)。
--         coAccounts 9 户 = 前端 CO_ACCOUNTS 快照照抄 (上线线 L07, id 1..9 → CA1..CA9,
--         V18 co_account 首批种子; 账号带空格照抄 —— 归一化正是这一页要防的事;
--         co_account_log 不种, 前端种子 9 户 logs 全空, 留痕由写动作现场落)。
--   前置: 无 —— exp_node 由 V18 migration 供给, 本文件不依赖他域 seed;
--         联调工作库 (oa_copy_w10) 的 auth/project/supplier/settle 等 seed 另行装载。
--   接管: V20 种的 3 个 0 余额占位账户 (镇江-招行基本户等) 随 DELETE FROM
--         bank_account 清出, 7 户演示档全量接管 (契约 §5-B)。
--   装载 (工作库 oa_copy_w10, 契约 §0):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w10 -f db/seed/fin.sql
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 载体行按 biz_object 圈定) ----------
DELETE FROM bank_flow_match;
DELETE FROM bank_parse_rule_log;
DELETE FROM bank_pull_batch_row;
DELETE FROM bank_pull_batch;
DELETE FROM bank_parse_rule;
DELETE FROM sys_field_data WHERE biz_object IN ('bank_account', 'bank_flow', 'bank_pull_batch');
DELETE FROM bank_flow;
DELETE FROM bank_account;
DELETE FROM cost;
DELETE FROM co_account_log;
DELETE FROM co_account;

-- ---------- 对公账户 7 户 (id 1..7 → BA-01..07; 照前端 BANK_ACCOUNTS) ----------
INSERT INTO bank_account (id, payer, bank, short_name, balance, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, '镇江嘉创', '工商银行', '嘉创工商银行', 3820000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (2, '镇江嘉创', '建设银行', '嘉创建设银行', 1250000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (3, '镇江嘉创', '江苏银行', '嘉创江苏银行',  680000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (4, '镇江嘉创', '浦发银行', '嘉创浦发银行',  410000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (5, '镇江嘉创', '招商银行', '嘉创招商银行',  920000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (6, '毕节嘉创', '农商银行', '毕节农商银行',  260000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (7, '马鞍山',   '中国银行', '马鞍山中行',     340000, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false);

SELECT setval(pg_get_serial_sequence('bank_account', 'id'), GREATEST((SELECT MAX(id) FROM bank_account), 1));

-- ---------- 解析规则 7 条 (id 1..7 → PR-01..07; E4 起 bankRules 读键有源) ----------
--   照前端 banks.ts PARSE_RULES 逐行同序 (规则页签行序 = id ASC, 与 mock 数组一致)。
--   date_col/payee_col/match_cols 三列 V19 NOT NULL 而本仓规则表单只收六键 (原站有列映射输入、
--   克隆裁掉) → 一律落与前端口径一致的占位值 (契约 fin.md §2); bank/payer 从所属账户带出。
--   bank_pull_batch 不种 (原站 bankBatches=0), 导入批次由 /bank 页写动作现生成。
INSERT INTO bank_parse_rule (id, name, bank, payer, acct_short, fmt, skip_rows,
                             date_col, payee_col, match_cols, enabled,
                             created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, '毕节-农商银行',        '农商银行', '毕节嘉创', '毕节农商银行', 'xlsx', 5, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (2, '马鞍山浪听-中国银行',  '中国银行', '马鞍山',   '马鞍山中行',   'xls',  8, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (3, '镇江-工商银行',        '工商银行', '镇江嘉创', '嘉创工商银行', 'csv',  4, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (4, '镇江-建设银行',        '建设银行', '镇江嘉创', '嘉创建设银行', 'xls',  0, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (5, '镇江-江苏银行',        '江苏银行', '镇江嘉创', '嘉创江苏银行', 'xls',  6, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (6, '镇江-浦发银行',        '浦发银行', '镇江嘉创', '嘉创浦发银行', 'xls',  5, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (7, '镇江-招商银行',        '招商银行', '镇江嘉创', '嘉创招商银行', 'xlsx', 6, '交易日期', '对方户名', '[]'::jsonb, true, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false);

SELECT setval(pg_get_serial_sequence('bank_parse_rule', 'id'), GREATEST((SELECT MAX(id) FROM bank_parse_rule), 1));

-- ---------- 银行流水 15 条 (id 1..15 → BF-001..015; 照前端 BANK_FLOWS, 全支出全待核销) ----------
INSERT INTO bank_flow (id, bank_account_id, trade_date, direction, amount, summary, counterparty,
                       node_id, src, corrected, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (15, 1, DATE '2026-08-08', 1, 13400,  '电费',            '国网江苏电力',
   (SELECT id FROM exp_node WHERE code = 'E3-2-1'), 1, false, 1, '2026-08-08 10:00:00', '2026-08-08 10:00:00', false),
  (14, 1, DATE '2026-08-05', 1, 498600, '嘉创7月份工资',   '嘉创7月份工资',
   (SELECT id FROM exp_node WHERE code = 'E1-1'),   1, false, 1, '2026-08-05 10:00:00', '2026-08-05 10:00:00', false),
  (13, 2, DATE '2026-07-22', 1, 2100,   '水费',            '镇江水务',
   (SELECT id FROM exp_node WHERE code = 'E3-2-2'), 1, false, 1, '2026-07-22 10:00:00', '2026-07-22 10:00:00', false),
  (12, 5, DATE '2026-07-20', 1, 78400,  '6月增值税申报',   '国家税务总局镇江市税务局',
   (SELECT id FROM exp_node WHERE code = 'E5-1'),   1, false, 1, '2026-07-20 10:00:00', '2026-07-20 10:00:00', false),
  (11, 1, DATE '2026-07-18', 1, 320,    '跨行汇划手续费',  '工商银行',
   (SELECT id FROM exp_node WHERE code = 'E4-1'),   1, true,  1, '2026-07-18 10:00:00', '2026-07-18 10:00:00', false),
  (10, 2, DATE '2026-07-15', 1, 96000,  'Q3 办公室房租',   '镇江保利物业',
   (SELECT id FROM exp_node WHERE code = 'E3-1'),   1, false, 1, '2026-07-15 10:00:00', '2026-07-15 10:00:00', false),
  (9,  1, DATE '2026-07-12', 1, 231000, '成都云标7月标注款', '成都云标数据服务有限公司',
   (SELECT id FROM exp_node WHERE code = 'E2-1'),   1, false, 1, '2026-07-12 10:00:00', '2026-07-12 10:00:00', false),
  (8,  1, DATE '2026-07-08', 1, 12800,  '电费',            '国网江苏电力',
   (SELECT id FROM exp_node WHERE code = 'E3-2-1'), 1, false, 1, '2026-07-08 10:00:00', '2026-07-08 10:00:00', false),
  (7,  1, DATE '2026-07-05', 1, 486200, '嘉创6月份工资',   '嘉创6月份工资',
   (SELECT id FROM exp_node WHERE code = 'E1-1'),   1, false, 1, '2026-07-05 10:00:00', '2026-07-05 10:00:00', false),
  (6,  5, DATE '2026-06-20', 1, 64200,  '5月增值税申报',   '国家税务总局镇江市税务局',
   (SELECT id FROM exp_node WHERE code = 'E5-1'),   1, false, 1, '2026-06-20 10:00:00', '2026-06-20 10:00:00', false),
  (5,  1, DATE '2026-06-14', 1, 198000, '成都云标6月标注款', '成都云标数据服务有限公司',
   (SELECT id FROM exp_node WHERE code = 'E2-1'),   1, false, 1, '2026-06-14 10:00:00', '2026-06-14 10:00:00', false),
  (4,  1, DATE '2026-06-09', 1, 11900,  '电费',            '国网江苏电力',
   (SELECT id FROM exp_node WHERE code = 'E3-2-1'), 1, false, 1, '2026-06-09 10:00:00', '2026-06-09 10:00:00', false),
  (3,  1, DATE '2026-06-05', 1, 471300, '嘉创5月份工资',   '嘉创5月份工资',
   (SELECT id FROM exp_node WHERE code = 'E1-1'),   1, false, 1, '2026-06-05 10:00:00', '2026-06-05 10:00:00', false),
  (2,  2, DATE '2026-05-15', 1, 96000,  'Q2 办公室房租',   '镇江保利物业',
   (SELECT id FROM exp_node WHERE code = 'E3-1'),   1, false, 1, '2026-05-15 10:00:00', '2026-05-15 10:00:00', false),
  (1,  1, DATE '2026-05-06', 1, 462800, '嘉创4月份工资',   '嘉创4月份工资',
   (SELECT id FROM exp_node WHERE code = 'E1-1'),   1, false, 1, '2026-05-06 10:00:00', '2026-05-06 10:00:00', false);

SELECT setval(pg_get_serial_sequence('bank_flow', 'id'), GREATEST((SELECT MAX(id) FROM bank_flow), 1));

-- ---------- 成本台账 40 条 (契约 §5-B 自洽子集; source: 1结算 2报销 3补认 5工资) ----------
INSERT INTO cost (id, node_id, period, amount, source, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  -- 结算派生段 (source=1): 照 settle.sql 已付结算单 SB-2606-S002 / SB-2607-S001
  (1,  (SELECT id FROM exp_node WHERE code = 'E2-4'), '2026-07', 165000, 1, 1, '2026-07-15 16:00:00', '2026-07-15 16:00:00', false),
  (2,  (SELECT id FROM exp_node WHERE code = 'E2-4'), '2026-08', 214800, 1, 1, '2026-08-06 09:59:00', '2026-08-06 09:59:00', false),
  -- 报销派生段 (source=2): 照 reim.sql 已付款档 BXMU2K8FDR (E2-2, paid 2026-09-15)
  (3,  (SELECT id FROM exp_node WHERE code = 'E2-2'), '2026-09', 460, 2, 1, '2026-09-15 16:32:08', '2026-09-15 16:32:08', false),
  -- 工资派生段 (source=5): 照前端 PAYROLL_PAYMENTS 九个月种子
  (4,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-01', 452000, 5, 1, '2026-02-05 10:00:00', '2026-02-05 10:00:00', false),
  (5,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-02', 448000, 5, 1, '2026-03-05 10:00:00', '2026-03-05 10:00:00', false),
  (6,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-03', 468000, 5, 1, '2026-04-03 10:00:00', '2026-04-03 10:00:00', false),
  (7,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-04', 472000, 5, 1, '2026-05-06 10:00:00', '2026-05-06 10:00:00', false),
  (8,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-05', 486200, 5, 1, '2026-06-05 10:00:00', '2026-06-05 10:00:00', false),
  (9,  (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-06', 486200, 5, 1, '2026-07-06 10:00:00', '2026-07-06 10:00:00', false),
  (10, (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-07', 486200, 5, 1, '2026-08-05 10:00:00', '2026-08-05 10:00:00', false),
  (11, (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-08', 498600, 5, 1, '2026-09-05 10:00:00', '2026-09-05 10:00:00', false),
  (12, (SELECT id FROM exp_node WHERE code = 'E1-1'), '2026-09', 498600, 5, 1, '2026-09-15 10:00:00', '2026-09-15 10:00:00', false),
  -- 补认段 (source=3): 照前端 SUPP_COST_ENTRIES (E4-1/E9 不收, 契约 §5-B)
  (13, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-01', 32000, 3, 1, '2026-01-05 10:00:00', '2026-01-05 10:00:00', false),
  (14, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-02', 32000, 3, 1, '2026-02-05 10:00:00', '2026-02-05 10:00:00', false),
  (15, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-03', 32000, 3, 1, '2026-03-05 10:00:00', '2026-03-05 10:00:00', false),
  (16, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-04', 32000, 3, 1, '2026-04-05 10:00:00', '2026-04-05 10:00:00', false),
  (17, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-05', 32000, 3, 1, '2026-05-05 10:00:00', '2026-05-05 10:00:00', false),
  (18, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-06', 32000, 3, 1, '2026-06-05 10:00:00', '2026-06-05 10:00:00', false),
  (19, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-07', 32000, 3, 1, '2026-07-05 10:00:00', '2026-07-05 10:00:00', false),
  (20, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-08', 32000, 3, 1, '2026-08-05 10:00:00', '2026-08-05 10:00:00', false),
  (21, (SELECT id FROM exp_node WHERE code = 'E3-1'), '2026-09', 32000, 3, 1, '2026-09-05 10:00:00', '2026-09-05 10:00:00', false),
  (22, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-01', 9800,  3, 1, '2026-01-05 10:00:00', '2026-01-05 10:00:00', false),
  (23, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-02', 8600,  3, 1, '2026-02-05 10:00:00', '2026-02-05 10:00:00', false),
  (24, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-03', 10400, 3, 1, '2026-03-05 10:00:00', '2026-03-05 10:00:00', false),
  (25, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-04', 11200, 3, 1, '2026-04-05 10:00:00', '2026-04-05 10:00:00', false),
  (26, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-05', 12600, 3, 1, '2026-05-05 10:00:00', '2026-05-05 10:00:00', false),
  (27, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-06', 13400, 3, 1, '2026-06-05 10:00:00', '2026-06-05 10:00:00', false),
  (28, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-07', 13400, 3, 1, '2026-07-05 10:00:00', '2026-07-05 10:00:00', false),
  (29, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-08', 12100, 3, 1, '2026-08-05 10:00:00', '2026-08-05 10:00:00', false),
  (30, (SELECT id FROM exp_node WHERE code = 'E3-2-1'), '2026-09', 11800, 3, 1, '2026-09-05 10:00:00', '2026-09-05 10:00:00', false),
  (31, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-01', 650, 3, 1, '2026-01-05 10:00:00', '2026-01-05 10:00:00', false),
  (32, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-02', 650, 3, 1, '2026-02-05 10:00:00', '2026-02-05 10:00:00', false),
  (33, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-03', 650, 3, 1, '2026-03-05 10:00:00', '2026-03-05 10:00:00', false),
  (34, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-04', 650, 3, 1, '2026-04-05 10:00:00', '2026-04-05 10:00:00', false),
  (35, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-05', 650, 3, 1, '2026-05-05 10:00:00', '2026-05-05 10:00:00', false),
  (36, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-06', 650, 3, 1, '2026-06-05 10:00:00', '2026-06-05 10:00:00', false),
  (37, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-07', 650, 3, 1, '2026-07-05 10:00:00', '2026-07-05 10:00:00', false),
  (38, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-08', 650, 3, 1, '2026-08-05 10:00:00', '2026-08-05 10:00:00', false),
  (39, (SELECT id FROM exp_node WHERE code = 'E3-2-2'), '2026-09', 650, 3, 1, '2026-09-05 10:00:00', '2026-09-05 10:00:00', false),
  (40, (SELECT id FROM exp_node WHERE code = 'E5-1'), '2026-09', 118000, 3, 1, '2026-09-20 10:00:00', '2026-09-20 10:00:00', false);

SELECT setval(pg_get_serial_sequence('cost', 'id'), GREATEST((SELECT MAX(id) FROM cost), 1));

-- ---------- 快照展示字段载体 (rule/monthIn/monthOut 与 source; 自然 identity 防撞他域行) ----------
INSERT INTO sys_field_data (biz_object, biz_id, data, created_by, created_at, updated_at, deleted) VALUES
  ('bank_account', 1, '{"rule":"镇江-工商银行（csv）","monthIn":1860000,"monthOut":1240000}', 1, now(), now(), false),
  ('bank_account', 2, '{"rule":"镇江-建设银行（xls）","monthIn":620000,"monthOut":410000}',   1, now(), now(), false),
  ('bank_account', 3, '{"rule":"镇江-江苏银行（xls）","monthIn":220000,"monthOut":186000}',   1, now(), now(), false),
  ('bank_account', 4, '{"rule":"镇江-浦发银行（xls）","monthIn":130000,"monthOut":96000}',    1, now(), now(), false),
  ('bank_account', 5, '{"rule":"镇江-招商银行（xlsx）","monthIn":380000,"monthOut":271000}',  1, now(), now(), false),
  ('bank_account', 6, '{"rule":"毕节-农商银行（xlsx）","monthIn":150000,"monthOut":132000}',  1, now(), now(), false),
  ('bank_account', 7, '{"rule":"马鞍山浪听-中国银行（xls）","monthIn":180000,"monthOut":154000}', 1, now(), now(), false),
  ('bank_flow', 15, '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 14, '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 13, '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 12, '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 11, '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 10, '{"source":"自动匹配"}',         1, now(), now(), false),
  ('bank_flow', 9,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 8,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 7,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 6,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 5,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 4,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 3,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false),
  ('bank_flow', 2,  '{"source":"自动匹配"}',         1, now(), now(), false),
  ('bank_flow', 1,  '{"source":"附录4 关键词归类"}', 1, now(), now(), false);

-- ---------- 公司账户 9 户 (id 1..9 → CA1..CA9; 照前端 CO_ACCOUNTS, 上线线 L07) ----------
--   「对方账号」口径: 哪个账号是自己人 (互转不算支出)、哪个是某银行的贷款还款户。
--   三主体覆盖 + 两枚还款账户, 账号带空格逐字照抄; kind 1 普通账户 2 还款账户。
--   co_account_log 不种 (前端种子 9 户 logs 全空)。
INSERT INTO co_account (id, payer, bank, acct_no, kind, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, '镇江嘉创', '工商银行', '1101 2340 0900 2231', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (2, '镇江嘉创', '建设银行', '3200 1662 1052 0004', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (3, '镇江嘉创', '江苏银行', '5231 0188 0001 2260', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (4, '镇江嘉创', '招商银行', '5109 0210 4610 0301', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (5, '镇江嘉创', '浦发银行', '9812 0078 0100 8866', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (6, '毕节嘉创', '农商银行', '8100 2201 0031 7742', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (7, '马鞍山',   '中国银行', '4055 6820 1188 0021', 1, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (8, '镇江嘉创', '工商银行', '1101 2340 0988 0001', 2, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false),
  (9, '镇江嘉创', '江苏银行', '5231 0188 0099 0001', 2, 1, '2026-05-01 09:00:00', '2026-09-01 09:00:00', false);

SELECT setval(pg_get_serial_sequence('co_account', 'id'), GREATEST((SELECT MAX(id) FROM co_account), 1));

COMMIT;

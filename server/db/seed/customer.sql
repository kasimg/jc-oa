-- =====================================================================
-- db/seed/customer.sql — 客户域演示数据 (D-cust 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录 (backend-plan 互不干扰规则), 故落在 db/seed/,
--         由各 D unit 自行装载; 不进任何自动流程, 不参与 Flyway 版本表。
--   幂等: 先清本域三张表 + 合同表再插, 可反复执行 (换库 / 重建后一条命令恢复)。
--   数据源: 与前端 src/data/customers.ts 逐行同源 (原站 2026-09-21 抓包 3 档 + [演示] 5 档),
--           两轨形状一致才能拿 API 轨截图对照 ref-customers-list.png。
--   装载:
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w2 -f db/seed/customer.sql
--     (工作库见 backend-plan「波1 运行时分配」: D-cust = oa_copy_w2)
--   注意时区: created_at 是 timestamptz, 会话时区非 Asia/Shanghai 时字面量会被换算偏移
--         (读回经 TimestamptzTypeHandler 按 JVM 默认时区还原), 故本文件显式钉住会话时区。
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 合同挂客户, 一并重建) ----------
DELETE FROM cus_customer_log;
DELETE FROM cus_customer_invoice;
DELETE FROM cus_contract;
DELETE FROM cus_customer;

-- ---------- 客户主档 9 档 (id 固定, 便于前端 hydrate 后跨批次引用) ----------
-- status: 0 启用 1 停用 (V8); short_name 汇总简称 (V11);
-- biz_owners/biz_owner: 商务负责人名单与首位兼容格 (V33), V178 起库层 CHECK 必填 ——
-- 演示值用 seed 用户昵称 (1=管理员 2=沈枭雄), 漏列会被 CHECK 当场炸错
INSERT INTO cus_customer (id, name, code, industry, contact_name, contact_phone, status, remark, short_name, biz_owners, biz_owner, created_by, created_at, updated_by, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1,   '声谷传媒有限公司',                        'KF-001',  '短视频',   '王经理', '13800005566',    0, '',                              '声谷传媒',  '沈枭雄', '沈枭雄', 1, '2025-11-03 09:00:00', 1, '2025-11-03 09:00:00', false),
  (2,   '字节跳动',                                'ZJ',      '短视频',   '良昱',   '6445646',        0, '',                              '字节',      '管理员', '管理员', 1, '2025-12-15 09:00:00', 1, '2025-12-15 09:00:00', false),
  (3,   '这是你的益达',                            '0855',    '短视频',   '甲',     '',               0, '',                              '益达',      '管理员', '管理员', 1, '2026-01-20 09:00:00', 1, '2026-01-20 09:00:00', false),
  (101, '[演示]快手科技(北京)有限公司',             'KS-001',  '短视频',   '田磊',   '13800001001',    0, '内容审核线主力客户，季度框架签约', '快手',      '沈枭雄', '沈枭雄', 1, '2026-06-02 10:00:00', 1, '2026-06-02 10:00:00', false),
  (102, '[演示]北京达佳互联信息技术有限公司',       'DJ-001',  '短视频',   '周颖',   '010-88886601',   0, '',                              '达佳互联',  '管理员', '管理员', 1, '2026-06-05 10:00:00', 1, '2026-06-05 10:00:00', false),
  (103, '[演示]上海哔哩哔哩科技有限公司',           'BL-001',  '游戏',     '顾凡',   '021-66668803',   0, '游戏动作采集试点',                '哔哩哔哩',  '沈枭雄', '沈枭雄', 1, '2026-06-11 10:00:00', 1, '2026-06-11 10:00:00', false),
  (104, '[演示]小马智行(北京)科技有限公司',         'XP-001',  '自动驾驶', '王曦',   '010-55667788',   0, '',                              '小马智行',  '管理员', '管理员', 1, '2026-06-20 10:00:00', 1, '2026-06-20 10:00:00', false),
  (105, '[演示]中启金融数据服务有限公司',           'JR-001',  '金融',     '刘倩',   '',               1, '回款周期过长，2026-08 起暂停新单', '中启金融',  '沈枭雄', '沈枭雄', 1, '2026-07-01 10:00:00', 1, '2026-07-01 10:00:00', false),
  (106, '[演示]星辰教育科技有限公司',               'EDU-01',  '教育',     '吴成东', '13700002202',    0, '',                              '星辰教育',  '管理员', '管理员', 1, '2026-07-08 10:00:00', 1, '2026-07-08 10:00:00', false);

SELECT setval(pg_get_serial_sequence('cus_customer', 'id'), 1000, false);

-- ---------- 开票信息 (1:N; 数组首条即「默认」抬头 → 靠 id 顺序承载) ----------
-- 抓包脏数据照抄: 客户 1/2 只有抬头、无税号 (原站存量行本身不满足其成组校验)
INSERT INTO cus_customer_invoice (id, customer_id, title, address, phone, bank_name, bank_account, mail_address, tax_no, created_by, created_at, updated_by, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1,  1,   '声谷传媒有限公司',                        '', '', '', '', '', '',                                       1, '2025-11-03 09:00:00', 1, '2025-11-03 09:00:00', false),
  (2,  2,   '个地方官的',                              '', '', '', '', '', '',                                       1, '2025-12-15 09:00:00', 1, '2025-12-15 09:00:00', false),
  (101,101, '[演示]快手科技(北京)有限公司',             '北京市海淀区上地十街10号', '010-88886601', '招商银行北京海淀科技金融支行', '110908019910901', '北京市海淀区知春路甲12号 前台收', '91110108MA01C1234A', 1, '2026-06-02 10:00:00', 1, '2026-06-02 10:00:00', false),
  (102,101, '[演示]快手科技(北京)有限公司',             '北京市海淀区上地十街10号', '010-88886602', '中国工商银行北京分行营业部',   '0200001209200188', '', '91110108MA01C1234A', 1, '2026-06-02 10:00:00', 1, '2026-06-02 10:00:00', false),
  (103,102, '[演示]北京达佳互联信息技术有限公司',       '北京市海淀区中关村南大街甲12号', '010-88886611', '中国银行北京中关村支行', '340066180910001', '', '91110108MA01D5678B', 1, '2026-06-05 10:00:00', 1, '2026-06-05 10:00:00', false),
  (104,103, '[演示]上海哔哩哔哩科技有限公司',           '上海市浦东新区金桥路56号1号楼', '021-66668800', '上海浦东发展银行张江支行', '9702015480000288', '上海市徐汇区宜山路700号普天信息产业园 收发室', '91310115MA1H12345C', 1, '2026-06-11 10:00:00', 1, '2026-06-11 10:00:00', false),
  (105,104, '[演示]小马智行(北京)科技有限公司',         '北京市昌平区机电院西路', '', '中信银行北京科技园支行', '8110701012701388', '', '91110108MA01E9012D', 1, '2026-06-20 10:00:00', 1, '2026-06-20 10:00:00', false);
-- 客户 3 (益达) / 105 (中启金融) / 106 (星辰教育) 无开票行 —— 对应前端 invoices: [] 形态

SELECT setval(pg_get_serial_sequence('cus_customer_invoice', 'id'), 1000, false);

-- ---------- 客户变更留痕 (演示「保存后会自动记录这次修改」) ----------
INSERT INTO cus_customer_log (id, customer_id, field_key, old_value, new_value, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 106, 'create', '', '[演示]星辰教育科技有限公司', 1, '2026-07-08 10:00:00'),
  (2, 105, 'status', '启用', '停用', 1, '2026-08-01 09:30:00'),
  (3, 105, 'note', '', '回款周期过长，2026-08 起暂停新单', 1, '2026-08-01 09:30:00');

SELECT setval(pg_get_serial_sequence('cus_customer_log', 'id'), 1000, false);

-- ---------- 客户合同 1 份 (照抓包 contracts 行: 框架协议 + 收款节点 + 附件) ----------
-- 状态不存列 (V21 定「由日期推算」); signed_on 空 = 草稿态, 本条为生效中演示
INSERT INTO cus_contract (id, no, name, customer_id, kind, amount, tax_rate, signed_on, from_date, to_date,
                          owner, terms, ended_on, ended_why, note, created_by, created_at, updated_by, updated_at, deleted, files, project_ids)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'HT-2026-001', '声谷传媒·数据标注框架合同', 1, '框架协议', 500000.00, 6.00, DATE '2026-09-01', DATE '2026-09-01', DATE '2027-08-31',
   '沈枭雄', '[{"k":"T1","name":"首付款","pct":30,"amount":150000,"dueOn":"2026-10-15","cond":"合同签署后"}]'::jsonb,
   NULL, '', '', 1, '2026-09-16 20:57:17', 1, '2026-09-16 20:57:17', false, '[]'::jsonb, '[]'::jsonb);

SELECT setval(pg_get_serial_sequence('cus_contract', 'id'), 1000, false);

COMMIT;

-- 校验 (期望: customers=9 档 / invoices=7 / logs=3 / contracts=1)
SELECT (SELECT count(*) FROM cus_customer)          AS customers,
       (SELECT count(*) FROM cus_customer_invoice)  AS invoices,
       (SELECT count(*) FROM cus_customer_log)      AS logs,
       (SELECT count(*) FROM cus_contract)          AS contracts;

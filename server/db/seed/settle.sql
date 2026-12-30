-- =====================================================================
-- db/seed/settle.sql — 结算域演示数据 (D-settle 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域表 (先子表后主表) 再 INSERT, 可反复执行; identity 表
--         显式 id 一律 OVERRIDING SYSTEM VALUE (D-proj/D-sup 坑; VALUES 形式
--         在列清单后、INSERT…SELECT 形式同样在列清单后)。
--   数据源: 与前端 src/data/settles.ts SETTLE_APPLIES 13 条逐行同源 (AGENTS 定稿:
--         原站 44 条申请的自洽子集 —— 主线演示档 + 在途/待处理 + 催促看板 12 月档),
--         挂本仓项目 PRJ-D101~D105/PMU446KKY 与供应商 seed 档 (supplier.sql):
--         mock S001(成都云标)→id 4 / S002(西安数联)→id 5 / S004(Ramon)→id 7 /
--         S-0001(数点科技)→id 1; 读侧 sup 输出 S-0004 等定宽编号 (D-sup 口径,
--         与 mock 字面差异属既定预期, 照 customer 先例)。
--   状态覆盖: 已结算×4 (喂开单链) + 待财务审批 + 待商务审批×4 (含 12 月
--         催促档×2) + 待供应商确认 + 待总经办审批 + 草稿 + 已回退 ver2。
--   steps: 文案/who/at 照 mock 逐字; role 无列 (读侧由 node 现算, SettleMapping);
--         **created_by 一律 NULL** (U08): 这一列是「哪个会话主体写的」, 读侧反查 sys_user
--         登录名当审批账号。演示档从来没有过真实点击, 填 1 会让界面在每张单上写「林川
--         (admin)」—— 那是假账号归属, 比不写更糟。留 NULL = 历史行无账号, 前端显「—」。
--         既有 dev 库靠 db/reset-dev.sh 重放本文件对齐 (本轮另跑了一条同语义的一次性 UPDATE);
--         不进 V33: 批1 只批准四项 schema/权限点值, 演示档的一个整数不占那个额度。
--         mock 供应商确认人 Ramon → 供应商档真联系人 R. Cruz (sup_contact id=9),
--         S004 系 bill 银行快照照供应商真档 (BDO Unibank), mock 的全局假
--         账户 (SUP_ACCOUNTS) 不搬 —— 自洽偏差, 实现报告已注明。
--   结算单 3 条: SB-2607-S001/SB-2606-S002 支付成功带 costAt (喂项目已付现金),
--         SB-2608-S004 待付款 (任务定稿调整, mock 为待供应商上传确认 —— 给 AP
--         付款待办留在办正例; logs 补齐上传/财务确认留痕自洽于该状态)。
--   settle_payer: 重建为字典 payer 行逐字 (短名 = dict_label; V15 种子「马鞍山」与字典一致)。
--   前置: db/seed/project.sql → db/seed/supplier.sql → db/seed/auth.sql → 本文件
--         (PRJ-D102~D105 项目档 project.sql 未收录, 由本文件末段补种 ——
--          NOT EXISTS 幂等守卫, 不进 DELETE 段; 与 ar.sql 补种段同源兼容)。
--   装载 (工作库 oa_copy_w9, 契约 §0):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w9 -f db/seed/settle.sql
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 明细 stage 载体一并重建, ar.sql 同款) ----------
DELETE FROM settle_urge_log;
DELETE FROM settle_bill_apply;
DELETE FROM settle_bill_log;
DELETE FROM settle_bill;
DELETE FROM settle_apply_step;
DELETE FROM settle_apply_line;
DELETE FROM settle_apply;
DELETE FROM settle_apply_batch;
DELETE FROM settle_payer;
DELETE FROM sys_field_data WHERE biz_object = 'settle_apply_line';

-- ---------- 打款公司字典 (照前端 PAYERS/PAYER_FULL 逐字, 见文件头说明) ----------
INSERT INTO settle_payer (id, code, name, full_name, enabled, created_at, updated_at)
OVERRIDING SYSTEM VALUE VALUES
    (1, 'ZJJC', '镇江嘉创',   '镇江嘉创网络科技有限公司', TRUE, now(), now()),
    (2, 'BJJC', '毕节嘉创',   '毕节嘉创数据服务有限公司', TRUE, now(), now()),
    (3, 'MAS',  '马鞍山', '马鞍山嘉创信息技术有限公司', TRUE, now(), now());

SELECT setval(pg_get_serial_sequence('settle_payer', 'id'), 100, false);

-- ---------- 结算申请 13 条 (status: 0 草稿 1 待商务 2 待供应商 3 待总经办 4 待财务
--            5 已结算 6 已回退; pay_way: 1 月中全付 2 月末全付 3 各半;
--            supplier_id/project_id 照文件头映射; L12/批2·2 起 amount_total =
--            Σ(ROUND(金额×coef/100)+奖惩) 新口径 —— 明细 coef 见文件尾 UPDATE) ----------
INSERT INTO settle_apply (id, code, project_id, project_name, supplier_id, supplier_name,
                          period, pay_month, pay_way, payer_id, payer_name, status, version,
                          amount_total, bonus_total, remark, initiator_name,
                          created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1,  'SA-2607-001', 7,  '[演示]快手·短视频内容审核三期', 4, '成都云标数据服务有限公司',
   '2026-07', '2026-07', 3, 1, '镇江嘉创', 5, 1, 148800, 0, '7 月结算', '沈枭雄',
   NULL, '2026-07-31 18:20:00', '2026-08-02 08:50:00', false),
  (2,  'SA-2607-002', 7,  '[演示]快手·短视频内容审核三期', 5, '西安数联标注科技有限公司',
   '2026-07', '2026-07', 3, 1, '镇江嘉创', 5, 1, 39920, -400, NULL, '沈枭雄',
   NULL, '2026-07-31 18:35:00', '2026-08-02 08:52:00', false),
  (3,  'SA-2607-003', 14, '[演示]中启金融·客服录音转写', 4, '成都云标数据服务有限公司',
   '2026-07', '2026-08', 2, 1, '镇江嘉创', 5, 1, 66000, 0, '项目尾量一次结清', '白慧娟',
   NULL, '2026-07-30 11:00:00', '2026-08-01 09:00:00', false),
  (4,  'SA-2608-004', 12, '[演示]哔哩哔哩·游戏动作采集', 7, '马尼拉 BPO Data Services Inc.',
   '2026-08', '2026-08', 1, 1, '镇江嘉创', 5, 1, 182000, 0, NULL, '赵一凡',
   NULL, '2026-08-25 10:10:00', '2026-08-27 09:10:00', false),
  (5,  'SA-2608-005', 13, '[演示]小马智行·点云预标注', 7, '马尼拉 BPO Data Services Inc.',
   '2026-08', '2026-09', 3, 1, '镇江嘉创', 4, 1, 312800, 0, NULL, '沈枭雄',
   NULL, '2026-08-28 16:40:00', '2026-08-30 10:00:00', false),
  (6,  'SA-2608-006', 1,  '声谷·智能标注一期', 4, '成都云标数据服务有限公司',
   '2026-08', '2026-09', 1, 1, '镇江嘉创', 1, 1, 1000, 0, NULL, '管理员',
   NULL, '2026-08-31 17:50:00', '2026-08-31 17:50:00', false),
  (7,  'SA-2609-007', 11, '[演示]达佳·直播切片标注一期', 5, '西安数联标注科技有限公司',
   '2026-09', '2026-09', 3, 1, '镇江嘉创', 2, 1, 8000, 0, NULL, '白慧娟',
   NULL, '2026-09-18 09:30:00', '2026-09-18 14:00:00', false),
  (8,  'SA-2609-008', 13, '[演示]小马智行·点云预标注', 7, '马尼拉 BPO Data Services Inc.',
   '2026-09', '2026-10', 2, 2, '毕节嘉创', 3, 1, 52940, 500, NULL, '沈枭雄',
   NULL, '2026-09-19 15:20:00', '2026-09-20 16:40:00', false),
  (9,  'SA-2609-009', 1,  '声谷·智能标注一期', 1, '数点科技有限公司',
   '2026-09', '2026-09', 3, 1, '', 0, 1, 250, 0, NULL, '管理员',
   NULL, '2026-09-21 10:05:00', '2026-09-21 10:05:00', false),
  (10, 'SA-2609-010', 14, '[演示]中启金融·客服录音转写', 4, '成都云标数据服务有限公司',
   '2026-09', '2026-09', 1, 1, '镇江嘉创', 6, 2, 2200, 0, '付款方式改为月末全付', '白慧娟',
   NULL, '2026-09-15 11:00:00', '2026-09-15 16:30:00', false),
  (11, 'SA-2612-011', 11, '[演示]达佳·直播切片标注一期', 5, '西安数联标注科技有限公司',
   '2026-12', '2026-12', 3, 1, '镇江嘉创', 1, 1, 500, 0, NULL, '白慧娟',
   NULL, '2026-12-02 10:00:00', '2026-12-02 10:00:00', false),
  (12, 'SA-2612-012', 11, '[演示]达佳·直播切片标注一期', 5, '西安数联标注科技有限公司',
   '2026-12', '2026-12', 3, 1, '镇江嘉创', 1, 1, 450, 0, NULL, '白慧娟',
   NULL, '2026-12-05 09:40:00', '2026-12-05 09:40:00', false),
  (13, 'SA-2612-013', 7,  '[演示]快手·短视频内容审核三期', 4, '成都云标数据服务有限公司',
   '2026-12', '2026-12', 3, 1, '镇江嘉创', 1, 1, 800, 0, NULL, '沈枭雄',
   NULL, '2026-12-08 14:15:00', '2026-12-08 14:15:00', false);

SELECT setval(pg_get_serial_sequence('settle_apply', 'id'), 100, false);
SELECT setval('settle_apply_batch_seq', 1, false);

-- ---------- 明细 13 行 (stage 无列不落, 读侧落 ""，契约冲突已列实现报告;
--            price NULL = 待定价行, 读侧 price/amount 出 "") ----------
INSERT INTO settle_apply_line (id, apply_id, data_type, unit, qty, price, amount, bonus,
                               remark, created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1,  1,  '内容审核', '条',   186000, 0.8, 148800, 0,    NULL, 1, '2026-07-31 18:20:00', '2026-07-31 18:20:00', false),
  (2,  2,  '违规归类', '条',   42000,  1.2, 50400, -400, '7 月抽检合格率未达标，按合同扣罚', 1, '2026-07-31 18:35:00', '2026-07-31 18:35:00', false),
  (3,  3,  '录音转写', '小时', 1200,   55,  66000, 0,    NULL, 1, '2026-07-30 11:00:00', '2026-07-30 11:00:00', false),
  (4,  4,  '动作采集', '组',   5200,   35,  182000, 0,   NULL, 1, '2026-08-25 10:10:00', '2026-08-25 10:10:00', false),
  (5,  5,  '点云 3D 框', '帧', 68000, 4.6, 312800, 0,   NULL, 1, '2026-08-28 16:40:00', '2026-08-28 16:40:00', false),
  (6,  6,  '语音转写', '条',   100,    10,  1000,  0,    NULL, 1, '2026-08-31 17:50:00', '2026-08-31 17:50:00', false),
  (7,  7,  '直播切片', '段',   3200,   2.5, 8000,  0,    NULL, 1, '2026-09-18 09:30:00', '2026-09-18 09:30:00', false),
  (8,  8,  '点云 3D 框', '帧', 12000, 4.6, 55200, 500,  '提前交付奖励', 1, '2026-09-19 15:20:00', '2026-09-19 15:20:00', false),
  (9,  9,  '短视频分类', '条', 50,    5,   250,   0,    NULL, 1, '2026-09-21 10:05:00', '2026-09-21 10:05:00', false),
  (10, 10, '录音转写', '小时', 40,     55,  2200,  0,    NULL, 1, '2026-09-15 11:00:00', '2026-09-15 11:00:00', false),
  (11, 11, '直播切片', '段',   200,    2.5, 500,   0,    NULL, 1, '2026-12-02 10:00:00', '2026-12-02 10:00:00', false),
  (12, 12, '直播切片', '段',   180,    2.5, 450,   0,    NULL, 1, '2026-12-05 09:40:00', '2026-12-05 09:40:00', false),
  (13, 13, '内容审核', '条',   1000,   0.8, 800,   0,    NULL, 1, '2026-12-08 14:15:00', '2026-12-08 14:15:00', false);

SELECT setval(pg_get_serial_sequence('settle_apply_line', 'id'), 100, false);

-- ---------- 明细 stage 载体 (settle_apply_line 无 stage 列 → sys_field_data 载体,
--            AR settleFiles §5-C1 先例; stage 文案照前端 mock 逐字; 不带显式 id ——
--            sys_field_data 为跨域共享表, identity 自然分配防撞他域行, uk 兜底) ----------
INSERT INTO sys_field_data (biz_object, biz_id, data, created_by, created_at, updated_at, deleted)
SELECT 'settle_apply_line', l.id,
       jsonb_build_object('stage', v.stage), 1,
       v.at::timestamptz, v.at::timestamptz, false
FROM (VALUES
  ('SA-2607-001', '内容审核',   '标注',     '2026-07-31 18:20:00'),
  ('SA-2607-002', '违规归类',   '质检',     '2026-07-31 18:35:00'),
  ('SA-2607-003', '录音转写',   '标注',     '2026-07-30 11:00:00'),
  ('SA-2608-004', '动作采集',   '数据采集', '2026-08-25 10:10:00'),
  ('SA-2608-005', '点云 3D 框', '标注',     '2026-08-28 16:40:00'),
  ('SA-2608-006', '语音转写',   '标注',     '2026-08-31 17:50:00'),
  ('SA-2609-007', '直播切片',   '标注',     '2026-09-18 09:30:00'),
  ('SA-2609-008', '点云 3D 框', '标注',     '2026-09-19 15:20:00'),
  ('SA-2609-009', '短视频分类', '标注',     '2026-09-21 10:05:00'),
  ('SA-2609-010', '录音转写',   '标注',     '2026-09-15 11:00:00'),
  ('SA-2612-011', '直播切片',   '标注',     '2026-12-02 10:00:00'),
  ('SA-2612-012', '直播切片',   '标注',     '2026-12-05 09:40:00'),
  ('SA-2612-013', '内容审核',   '标注',     '2026-12-08 14:15:00')
) AS v(acode, dtype, stage, at)
JOIN settle_apply sa ON sa.code = v.acode AND NOT sa.deleted
JOIN settle_apply_line l ON l.apply_id = sa.id AND l.data_type = v.dtype;

-- ---------- 流转留痕 35 步 (文案/who/at 照 mock 逐字; action: 1 提交 2 通过 3 驳回;
--            version 快照当时 ver; Ramon → R. Cruz 照供应商档, 见文件头说明) ----------
INSERT INTO settle_apply_step (id, apply_id, version, node, action, operator_name, comment, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  -- SA-2607-001 已结算 (五节点全通过)
  (1,  1, 1, 'PM 提交',     1, '沈枭雄', '7 月结算', NULL, '2026-07-31 18:20:00'),
  (2,  1, 1, '商务审批',   2, '林川',   '口径无误', NULL, '2026-08-01 09:10:00'),
  (3,  1, 1, '供应商确认', 2, '张云',   '核对无误', NULL, '2026-08-01 15:10:00'),
  (4,  1, 1, '总经理审批', 2, '王建国', '同意', NULL, '2026-08-01 17:40:00'),
  (5,  1, 1, '财务审批',   2, '周敏',   '通过', NULL, '2026-08-02 08:50:00'),
  -- SA-2607-002 已结算
  (6,  2, 1, 'PM 提交',     1, '沈枭雄', '7 月质检量', NULL, '2026-07-31 18:35:00'),
  (7,  2, 1, '商务审批',   2, '林川',   '通过', NULL, '2026-08-01 09:12:00'),
  (8,  2, 1, '供应商确认', 2, '孙毅',   '认可扣罚', NULL, '2026-08-01 16:05:00'),
  (9,  2, 1, '总经理审批', 2, '王建国', '同意', NULL, '2026-08-01 17:42:00'),
  (10, 2, 1, '财务审批',   2, '周敏',   '通过', NULL, '2026-08-02 08:52:00'),
  -- SA-2607-003 已结算
  (11, 3, 1, 'PM 提交',     1, '白慧娟', '尾量结清', NULL, '2026-07-30 11:00:00'),
  (12, 3, 1, '商务审批',   2, '林川',   '通过', NULL, '2026-07-30 14:20:00'),
  (13, 3, 1, '供应商确认', 2, '张云',   '确认', NULL, '2026-07-31 10:00:00'),
  (14, 3, 1, '总经理审批', 2, '王建国', '同意', NULL, '2026-07-31 16:30:00'),
  (15, 3, 1, '财务审批',   2, '周敏',   '排 8 月批次', NULL, '2026-08-01 09:00:00'),
  -- SA-2608-004 已结算
  (16, 4, 1, 'PM 提交',     1, '赵一凡', '全量交付', NULL, '2026-08-25 10:10:00'),
  (17, 4, 1, '商务审批',   2, '林川',   '通过', NULL, '2026-08-25 15:00:00'),
  (18, 4, 1, '供应商确认', 2, 'R. Cruz', 'OK', NULL, '2026-08-26 09:30:00'),
  (19, 4, 1, '总经理审批', 2, '王建国', '同意', NULL, '2026-08-26 17:00:00'),
  (20, 4, 1, '财务审批',   2, '周敏',   '通过', NULL, '2026-08-27 09:10:00'),
  -- SA-2608-005 待财务审批 (四节点过, 压财务演示「牵连等待」)
  (21, 5, 1, 'PM 提交',     1, '沈枭雄', '8 月点云量', NULL, '2026-08-28 16:40:00'),
  (22, 5, 1, '商务审批',   2, '林川',   '通过', NULL, '2026-08-29 09:20:00'),
  (23, 5, 1, '供应商确认', 2, 'R. Cruz', '确认', NULL, '2026-08-29 14:10:00'),
  (24, 5, 1, '总经理审批', 2, '王建国', '同意', NULL, '2026-08-30 10:00:00'),
  -- SA-2608-006 待商务审批
  (25, 6, 1, 'PM 提交', 1, '管理员', '8 月语音转写量', NULL, '2026-08-31 17:50:00'),
  -- SA-2609-007 待供应商确认
  (26, 7, 1, 'PM 提交',   1, '白慧娟', '9 月切片量', NULL, '2026-09-18 09:30:00'),
  (27, 7, 1, '商务审批', 2, '林川',   '通过', NULL, '2026-09-18 14:00:00'),
  -- SA-2609-008 待总经办审批
  (28, 8, 1, 'PM 提交',     1, '沈枭雄', '9 月增量', NULL, '2026-09-19 15:20:00'),
  (29, 8, 1, '商务审批',   2, '林川',   '通过', NULL, '2026-09-20 10:00:00'),
  (30, 8, 1, '供应商确认', 2, 'R. Cruz', '确认', NULL, '2026-09-20 16:40:00'),
  -- SA-2609-009 草稿 (steps 空)
  -- SA-2609-010 已回退 ver2 (驳回留痕 ok=false)
  (31, 10, 1, 'PM 提交',   1, '白慧娟', '9 月量', NULL, '2026-09-15 11:00:00'),
  (32, 10, 2, '商务审批', 3, '林川',   '付款方式与合同不符，改月末全付', NULL, '2026-09-15 16:30:00'),
  -- 12 月催促档×3 (待商务审批)
  (33, 11, 1, 'PM 提交', 1, '白慧娟', '12 月切片量', NULL, '2026-12-02 10:00:00'),
  (34, 12, 1, 'PM 提交', 1, '白慧娟', '12 月补量', NULL, '2026-12-05 09:40:00'),
  (35, 13, 1, 'PM 提交', 1, '沈枭雄', '12 月审核量', NULL, '2026-12-08 14:15:00');

SELECT setval(pg_get_serial_sequence('settle_apply_step', 'id'), 100, false);

-- ---------- 结算单 3 条 (status: 0 待供应商上传确认 1 待财务确认 2 待付款 3 支付成功;
--            ck_settle_bill_split 强制 mid+end=amount; cost_at/cost_node_id V19;
--            SB-2608-S004 任务定稿调整待付款 (mock 为待供应商上传确认) ----------
INSERT INTO settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name, pay_month,
                         periods, amount, bonus, status, is_supplement, stamp_count, invoice_count,
                         generated_by_name, account_id, bank_snapshot, account_snapshot,
                         amount_mid, amount_end, batch_note, pay_note, pay_note_logs,
                         paid_at, cost_at, cost_node_id, version,
                         created_by, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'SB-2607-S001', 4, '成都云标数据服务有限公司', 1, '镇江嘉创', '2026-07', '["2026-07"]'::jsonb,
   214800, 0, 3, false, 1, 1, '张云',
   (SELECT id FROM sup_bank_account WHERE supplier_id = 4 AND deleted = false LIMIT 1),
   '工商银行成都分行', '4402****9981', 74400, 140400, '月中月末各半 + 月末全付',
   '月中批已排入 8 月 15 日网银批次',
   '[{"at":"2026-08-04 09:20","who":"周敏","from":"—","to":"月中批已排入 8 月 15 日网银批次"}]'::jsonb,
   '2026-08-06 09:59:00', DATE '2026-08-06', (SELECT id FROM exp_node WHERE code = 'E2-4'), 1,
   1, '2026-08-02 10:20:00', '2026-08-06 09:59:00', false),
  (2, 'SB-2608-S004', 7, '马尼拉 BPO Data Services Inc.', 1, '镇江嘉创', '2026-08', '["2026-08"]'::jsonb,
   182000, 0, 2, false, 1, 1, 'R. Cruz',
   (SELECT id FROM sup_bank_account WHERE supplier_id = 7 AND deleted = false LIMIT 1),
   'BDO Unibank', '0023****1190', 182000, 0, '月中（15日）全付', '',
   '[]'::jsonb, NULL, NULL, NULL, 1,
   1, '2026-09-02 10:00:00', '2026-09-05 10:00:00', false),
  (3, 'SB-2606-S002', 5, '西安数联标注科技有限公司', 1, '镇江嘉创', '2026-06', '["2026-06"]'::jsonb,
   165000, 0, 3, false, 1, 1, '孙毅',
   (SELECT id FROM sup_bank_account WHERE supplier_id = 5 AND deleted = false LIMIT 1),
   '建设银行西安分行', '6210****4432', 165000, 0, '月中全付', '',
   '[]'::jsonb, '2026-07-15 16:00:00', DATE '2026-07-15', (SELECT id FROM exp_node WHERE code = 'E2-4'), 1,
   1, '2026-07-03 10:00:00', '2026-07-15 16:00:00', false);

SELECT setval(pg_get_serial_sequence('settle_bill', 'id'), 100, false);

-- ---------- 结算单↔申请 (SB-2607-S001 并 SA-2607-001/003; 其余空挂) ----------
INSERT INTO settle_bill_apply (id, bill_id, apply_id)
OVERRIDING SYSTEM VALUE VALUES (1, 1, 1), (2, 1, 3);

SELECT setval(pg_get_serial_sequence('settle_bill_apply', 'id'), 100, false);

-- ---------- 结算单材料 (盖章件/发票 JSONB, 形状 {id,name,size,type,at,by}) ----------
UPDATE settle_bill SET
  stamp_files = '[{"id":"stamp-s001-07","name":"成都云标-2026-07-结算单(盖章).pdf","size":284160,"type":"application/pdf","at":"2026-08-03 10:00","by":"张云"}]'::jsonb,
  inv_files   = '[{"id":"inv-s001-07","name":"成都云标-专票-214,800.pdf","size":198432,"type":"application/pdf","at":"2026-08-03 10:00","by":"张云"}]'::jsonb
WHERE id = 1;
UPDATE settle_bill SET
  stamp_files = '[{"id":"stamp-SB-2608-S004-1","name":"马尼拉 BPO Data Services Inc.-2026-08-结算单(盖章).pdf","size":265980,"type":"application/pdf","at":"2026-09-03 09:00","by":"R. Cruz"}]'::jsonb,
  inv_files   = '[{"id":"inv-SB-2608-S004-1","name":"马尼拉 BPO Data Services Inc.-专票-182,000.pdf","size":187220,"type":"application/pdf","at":"2026-09-03 09:00","by":"R. Cruz"}]'::jsonb
WHERE id = 2;
UPDATE settle_bill SET
  stamp_files = '[{"id":"stamp-s002-06","name":"西安数联-2026-06-结算单(盖章).pdf","size":265980,"type":"application/pdf","at":"2026-07-04 10:12","by":"孙毅"}]'::jsonb,
  inv_files   = '[{"id":"inv-s002-06","name":"西安数联-专票-165,000.pdf","size":187220,"type":"application/pdf","at":"2026-07-04 10:12","by":"孙毅"}]'::jsonb
WHERE id = 3;

-- ---------- 结算单留痕 13 条 (act 文案照 mock 逐字; created_at 定序 = 前端数组序) ----------
INSERT INTO settle_bill_log (id, bill_id, action, detail, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  -- SB-2607-S001 全链 5 条 (照 mock)
  (1,  1, '生成结算单',     '聚合 2 张已完成申请', '张云', NULL, '2026-08-02 10:20:00'),
  (2,  1, '发起结算单申请', '状态 → 待供应商上传确认', '周敏', NULL, '2026-08-02 10:25:00'),
  (3,  1, '上传材料并确认', '盖章件 1 份 + 发票 1 份，状态 → 待财务确认', '张云', NULL, '2026-08-03 10:00:00'),
  (4,  1, '财务确认',       '材料核对无误，进入待付款，拆批：月中 74,400 / 月末 140,400', '周敏', NULL, '2026-08-04 09:10:00'),
  (5,  1, '付款结果',       '支付成功；成本计入「生产成本-项目成本 / 外协采购」', '管理员', NULL, '2026-08-06 09:59:00'),
  -- SB-2608-S004 待付款 (生成/发起/上传/财务确认 4 条, 自洽于状态)
  (6,  2, '生成结算单',     '聚合 1 张已完成申请', 'R. Cruz', NULL, '2026-09-02 10:00:00'),
  (7,  2, '发起结算单申请', '状态 → 待供应商上传确认', '周敏', NULL, '2026-09-02 10:05:00'),
  (8,  2, '上传材料并确认', '盖章件 1 份 + 发票 1 份，状态 → 待财务确认', 'R. Cruz', NULL, '2026-09-03 09:00:00'),
  (9,  2, '财务确认',       '材料核对无误，进入待付款，拆批：月中 182,000 / 月末 0', '周敏', NULL, '2026-09-05 10:00:00'),
  -- SB-2606-S002 支付成功 (照 mock, 遗留空挂单)
  (10, 3, '生成结算单',     NULL, '孙毅', NULL, '2026-07-03 10:00:00'),
  (11, 3, '上传材料并确认', '盖章件 1 份 + 发票 1 份', '孙毅', NULL, '2026-07-04 10:12:00'),
  (12, 3, '财务确认',       '材料核对无误，进入待付款', '周敏', NULL, '2026-07-05 09:00:00'),
  (13, 3, '付款结果',       '银行流水回传匹配，支付成功；成本计入「生产成本-项目成本 / 外协采购」', '周敏', NULL, '2026-07-15 16:00:00');

SELECT setval(pg_get_serial_sequence('settle_bill_log', 'id'), 100, false);

-- ---------- 催办 1 条 (照 mock URGE_LOGS[0]; F85 起 channels 出数组、note = 弹窗里的催促说明) ----------
INSERT INTO settle_urge_log (id, code, month, target, channels, note, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'UG-001', '2026-12', '白慧娟', '["站内消息","企业微信"]'::jsonb,
   '请尽快完成本月结算申请',
   '周敏', 1, '2026-12-03 09:20:00');

SELECT setval(pg_get_serial_sequence('settle_urge_log', 'id'), 100, false);

-- ---------- 演示项目档补种 (project.sql 未收录的 D102~D105; 幂等 NOT EXISTS 守卫;
--            与 db/seed/ar.sql 补种段同源 —— 两文件先后装载互不冲突;
--            负责人三列口径同 ar.sql: pms=[pm], 商务=客户池首位, V178 闸) ----------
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

COMMIT;

-- ---------- 明细 coef (L12/批2·2, V34 settle_apply_line.coef 默认 100; 只改两枚演示档,
--            金额口径 = ROUND(50400×80/100)-400=39920 / ROUND(55200×95/100)+500=52940,
--            与前端 mock 逐字同数; 其余行缺省 100 不动) ----------
UPDATE settle_apply_line SET coef = 80 WHERE apply_id = 2 AND data_type = '违规归类';
UPDATE settle_apply_line SET coef = 95 WHERE apply_id = 8 AND data_type = '点云 3D 框';

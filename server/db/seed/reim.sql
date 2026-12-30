-- =====================================================================
-- db/seed/reim.sql — 报销域演示数据 (D-reim 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域三表 再 INSERT, 可反复执行; identity 表显式 id
--         一律 OVERRIDING SYSTEM VALUE (D-proj/D-sup 坑; VALUES 形式在列清单后)。
--   数据源: 与前端 src/data/reimbursements.ts REIMBURSEMENTS 7 档逐行同源
--         (4 原站快照 BXMU3YPI9Q/BXMU41IW1T/BXMU41XQJZ/BXMU9NHRQN + 3 演示:
--          待总经办审批 / 已付款挂项目 / 已驳回 ver2 双驳回留痕)。
--   依赖顺序: db/seed/project.sql 先行 (PMU446KKY 档); exp_node 由 V18 migration
--         自带; sys_user 演示账号缺则补 —— demo_pa2 若 auth.sql 已建仅补昵称
--         「演示助理乙」(读侧 account 昵称反查逐字保真), 陈珊/管理员 自建 reimseed_90x;
--         周敏只出现在留痕 who (operator_name 文本快照), 无需账号存在。
--         注意: 这三个演示账号只服务**主表**的申请人归属与读侧 account 反查;
--         reim_log.created_by 自 U09 起一律 NULL (审批账号只认真实点击，见下面留痕段注释)。
--   口径: paid_on 是 DATE 列 —— mock 已付款档 payAt 快照字面量「2026-09-15 16:32:08」
--         时刻部分落不进, 快照保真差异见契约 §5-B (读侧直出 yyyy-MM-dd)。
--   装载 (工作库 oa_copy_w6, 契约 §0):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w6 -f db/seed/reim.sql
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表) ----------
DELETE FROM reim_proj_log;
DELETE FROM reim_log;
DELETE FROM reim_reimbursement;

-- ---------- 演示账号 (缺则补; 昵称照 mock person, 使读侧 account 反查逐字一致) ----------
INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password, pwd_wrong_count)
SELECT v.username, v.nickname, 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0
FROM (VALUES ('demo_pa2', '演示助理乙'), ('reimseed_902', '陈珊'), ('reimseed_903', '管理员'))
     AS v(username, nickname)
WHERE NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = v.username AND NOT u.deleted);

UPDATE sys_user SET nickname = '演示助理乙'
WHERE username = 'demo_pa2' AND NOT deleted AND (nickname IS NULL OR nickname = '');

-- ---------- 主档 7 档 (state: 0 待财务 1 待总经办 2 待付款 3 已付款 4 已驳回; fee: 1 项目 2 非项目 3 研发) ----------
INSERT INTO reim_reimbursement (id, code, user_id, person_name, dept, amount, reason, fee_type,
    project_id, project_name, node_id, pay_note, state, invoice_count, paid_on, ver, reject_note,
    created_by, created_at, updated_by, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'BXMU3YPI9Q', (SELECT id FROM sys_user WHERE username='demo_pa2' AND NOT deleted LIMIT 1), '演示助理乙', '项目部', 100, '111', 2,
   NULL, NULL, NULL, '', 0, 1, NULL, 1, NULL,
   (SELECT id FROM sys_user WHERE username='demo_pa2' AND NOT deleted LIMIT 1), '2026-09-16 18:22:25'::timestamptz,
   (SELECT id FROM sys_user WHERE username='demo_pa2' AND NOT deleted LIMIT 1), '2026-09-16 18:22:25'::timestamptz, FALSE),
  (2, 'BXMU41IW1T', (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '陈珊', NULL, 350, '云计算资源采购-云服务器续费', 3,
   NULL, NULL, NULL, '', 0, 1, NULL, 1, NULL,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-16 19:51:41'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-16 19:51:41'::timestamptz, FALSE),
  (3, 'BXMU41XQJZ', (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '陈珊', '项目部', 350, '云服务器续费 3 个月, 标注平台运维', 2,
   NULL, NULL, NULL, '', 0, 1, NULL, 1, NULL,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-16 20:03:13'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-16 20:03:13'::timestamptz, FALSE),
  (4, 'BXMU9NHRQN', (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '管理员', '镇江嘉创', 99.99, '测试', 1,
   (SELECT id FROM prj_project WHERE code='PMU446KKY' AND NOT deleted LIMIT 1), '声谷·智能标注一期',
   (SELECT id FROM exp_node WHERE code='E1' LIMIT 1), '费用报销', 2, 1, NULL, 1, NULL,
   (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '2026-09-20 17:59:34'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '2026-09-20 18:06:11'::timestamptz, FALSE),
  (5, 'BXMUA7T3MK', (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '陈珊', '商务部', 1280, '客户现场验收差旅(高铁+住宿 2 晚)', 1,
   (SELECT id FROM prj_project WHERE code='PMU446KKY' AND NOT deleted LIMIT 1), '声谷·智能标注一期',
   (SELECT id FROM exp_node WHERE code='E3-5' LIMIT 1), '差旅费报销', 1, 1, NULL, 1, NULL,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-18 09:12:03'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-19 10:20:41'::timestamptz, FALSE),
  (6, 'BXMU2K8FDR', (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '管理员', '总经办', 460, '标注平台测试服务器续费', 1,
   (SELECT id FROM prj_project WHERE code='PMU446KKY' AND NOT deleted LIMIT 1), '声谷·智能标注一期',
   (SELECT id FROM exp_node WHERE code='E2-2' LIMIT 1), '技术服务费', 3, 1, DATE '2026-09-15', 1, NULL,
   (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '2026-09-10 11:02:17'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_903' AND NOT deleted LIMIT 1), '2026-09-15 16:32:08'::timestamptz, FALSE),
  (7, 'BXMUC5R1QZ', (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '陈珊', '项目部', 890, '项目组季度聚餐', 2,
   NULL, NULL, NULL, '', 4, 1, NULL, 2, '非项目费用需事前报备，本笔不予报销',
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-14 15:30:00'::timestamptz,
   (SELECT id FROM sys_user WHERE username='reimseed_902' AND NOT deleted LIMIT 1), '2026-09-16 10:15:02'::timestamptz, FALSE);

-- ---------- 费用发生日期/费用归属月 (V382): 演示档按 created_at 所在月补齐 ----------
UPDATE reim_reimbursement
   SET occurred_on = COALESCE(occurred_on, created_at::date),
       attribution_month = COALESCE(attribution_month, to_char(created_at, 'YYYY-MM'));

-- ---------- 发票/附件 (V31 inv_files JSONB; invoice_count 为其张数) ----------
UPDATE reim_reimbursement SET inv_files = v.files
FROM (VALUES
  (1, '[{"id":"mu3youkf-m8iqy9vr","name":"9d217a6c08f0476d3dd7758c68da56f7.png","size":2464,"type":"image/png"}]'::jsonb),
  (2, '[{"id":"mu41iv5d-ufgnelc5","name":"invoice.png","size":4098,"type":"image/png"}]'::jsonb),
  (3, '[{"id":"mu41xpra-yc45tqqi","name":"invoice.png","size":4098,"type":"image/png"}]'::jsonb),
  (4, '[{"id":"mu9nhpbu-491sdcfq","name":"模板.xlsx","size":5391,"type":"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"}]'::jsonb),
  (5, '[{"id":"mua7t3k1-x2p9qrwv","name":"差旅发票.pdf","size":121088,"type":"application/pdf"}]'::jsonb),
  (6, '[{"id":"mu2k8fd2-j8n4xk2m","name":"invoice.jpg","size":204800,"type":"image/jpeg"}]'::jsonb),
  (7, '[{"id":"muc5r1q9-3t7wz8vb","name":"聚餐发票.png","size":153600,"type":"image/png"}]'::jsonb)
) AS v(id, files)
WHERE reim_reimbursement.id = v.id;

-- ---------- 流程留痕 16 条 (append-only; who=operator_name 文本快照, 时间正序按 id) ----------
-- created_by 一律 NULL: 这些是**演示档**，从来没有过真实点击。U09 起读侧把 created_by 反查成
-- sys_user.username 下发成 logs[].acct (= 甲方 0924-2#4 要的「实际审批人的审批账号」)，
-- 留着一个演示账号就是声称「demo_pa2/reimseed_902 这位点过这一格」，其中 demo_pa2 还是真人员工
-- 的账号 —— 假账号归属比不写更糟，前端于是显「演示助理乙（—）」。与 db/seed/settle.sql 同口径 (U08)。
-- 主表 reim_reimbursement 的 user_id/created_by **不动**: 那是「申请人归属」，被数据范围 (ScopeRules)
-- 与写闸在用，清成 NULL 会把演示档全筛没，与本行的审批账号是两件事。
INSERT INTO reim_log (id, reim_id, action, detail, operator_name, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  ( 1, 1, 'APPLY',   '发起报销申请', '演示助理乙', NULL, '2026-09-16 18:22:25'::timestamptz),
  ( 2, 2, 'APPLY',   '发起报销申请', '陈珊',   NULL, '2026-09-16 19:51:41'::timestamptz),
  ( 3, 3, 'APPLY',   '发起报销申请', '陈珊',   NULL, '2026-09-16 20:03:13'::timestamptz),
  ( 4, 4, 'APPLY',   '发起报销申请', '管理员', NULL, '2026-09-20 17:59:34'::timestamptz),
  ( 5, 4, 'FINANCE', '财务审批通过 · 打款备注=费用报销', '管理员', NULL, '2026-09-20 17:59:34'::timestamptz),
  ( 6, 4, 'GM',      '总经办审批通过，生成付款待办', '管理员', NULL, '2026-09-20 18:06:11'::timestamptz),
  ( 7, 5, 'APPLY',   '发起报销申请', '陈珊',   NULL, '2026-09-18 09:12:03'::timestamptz),
  ( 8, 5, 'FINANCE', '财务审批通过 · 打款备注=差旅费报销', '周敏', NULL, '2026-09-19 10:20:41'::timestamptz),
  ( 9, 6, 'APPLY',   '发起报销申请', '管理员', NULL, '2026-09-10 11:02:17'::timestamptz),
  (10, 6, 'FINANCE', '财务审批通过 · 打款备注=技术服务费', '周敏', NULL, '2026-09-10 14:05:52'::timestamptz),
  (11, 6, 'GM',      '总经办审批通过，生成付款待办', '管理员', NULL, '2026-09-11 09:16:20'::timestamptz),
  (12, 6, 'PAY',     '支付成功，打款完成 · 计入项目支出', '周敏', NULL, '2026-09-15 16:32:08'::timestamptz),
  (13, 7, 'APPLY',   '发起报销申请', '陈珊',   NULL, '2026-09-14 15:30:00'::timestamptz),
  (14, 7, 'REJECT',  '驳回 · 发票金额与申请金额不符', '周敏', NULL, '2026-09-15 09:42:10'::timestamptz),
  (15, 7, 'REDO',    '修改并重新提交（第 2 版）', '陈珊', NULL, '2026-09-15 14:08:33'::timestamptz),
  (16, 7, 'REJECT',  '驳回 · 非项目费用需事前报备，本笔不予报销', '周敏', NULL, '2026-09-16 10:15:02'::timestamptz);

-- ---------- 复位 identity 序列 (显式 id 不推进序列, 不复位则首个 launch insert 撞主键) ----------
SELECT setval(pg_get_serial_sequence('reim_reimbursement','id'), GREATEST((SELECT MAX(id) FROM reim_reimbursement), 1));
SELECT setval(pg_get_serial_sequence('reim_log','id'), GREATEST((SELECT MAX(id) FROM reim_log), 1));
SELECT setval(pg_get_serial_sequence('reim_proj_log','id'), GREATEST((SELECT COALESCE(MAX(id), 0) FROM reim_proj_log), 1));

COMMIT;

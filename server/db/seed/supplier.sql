-- =====================================================================
-- db/seed/supplier.sql — 供应商域演示数据 (D-sup 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域八表 (+ sys_field_data 仅清 supplier 命名空间) 再 INSERT,
--         可反复执行; identity 表显式 id 一律 OVERRIDING SYSTEM VALUE (D-proj 坑)。
--   数据源: 与前端 src/data/suppliers.ts SUPPLIERS 12 家逐行同源 (2026-09-21 快照)。
--   编号归一: mock 档 S-0025/S001 等历史编号按契约 §1 归一为 S-00xx 定宽 ——
--         id = mock 数组序 1..12 (前端 id 串与 mock 不同属预期差异, 照 customer 先例)。
--   口径: 待完善空壳 team_type=1/vat_rate=13 占位 (读侧归一 ""), founded_on/idExp 空档
--         存哨兵 1970-01-01; accounts 首条入 sup_bank_account (uk 单条), 余条进
--         sys_field_data 载体 extraAccounts; tags 同载体; 留痕 who=created_by 反查
--         sys_user —— 本文件自建 supseed_901~903 演示账号 (沈枭雄/管理员/林川), who 逐字保真。
--   装载 (工作库 oa_copy_w5, 契约 §0):
--     PGPASSWORD=*** psql -h 127.0.0.1 -p 15432 -U oa -d oa_copy_w5 -f db/seed/supplier.sql
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空本域 (先子表后主表; 载体仅清本域 biz_object) ----------
DELETE FROM sys_field_data WHERE biz_object = 'supplier';
DELETE FROM sup_change_log;
DELETE FROM sup_invite;
DELETE FROM sup_file;
DELETE FROM sup_exp;
DELETE FROM sup_change_req;
DELETE FROM sup_contact;
DELETE FROM sup_bank_account;
DELETE FROM sup_supplier;

-- ---------- 留痕演示账号 (缺则补; 昵称照 mock who, 使留痕 who 反查逐字一致) ----------
INSERT INTO sys_user (username, nickname, user_type, password, status, must_change_password, pwd_wrong_count)
SELECT v.username, v.nickname, 0, '$2a$10$AnEhZNpTTb5Tz6YWkz84G.ocmRb3u/aDMO.qQIMZ3ntI4eJyuFTSi', 0, FALSE, 0
FROM (VALUES ('supseed_901', '沈枭雄'), ('supseed_902', '管理员'), ('supseed_903', '林川'))
     AS v(username, nickname)
WHERE NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = v.username AND NOT u.deleted);

-- ---------- 主档 12 档 (status: 0 启用 1 停用 2 待供应商完善) ----------
INSERT INTO sup_supplier (id, name, team_type, overseas, category, legal_name, id_card_no,
    person_id_no, register_country, register_province, register_city, register_address,
    registered_capital, founded_on, first_coop_on, revenue_share_pct, last_year_revenue,
    credit_code, license_expiry, vat_rate, special_invoice, coop_agreement, tax_credit_level,
    person_id_type, person_id_expiry, status, headcount, agreement_no, credit_report_expiry,
    created_by, created_at, updated_by, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, '数点科技有限公司', 1, FALSE, '标注团队', '肥嘟嘟', '440300199001010024', '440300199001010024', '的风格梵蒂冈电饭锅的', NULL, NULL, '的风格梵蒂冈电饭锅地方', 555, DATE '2020-01-06', DATE '2026-09-03', 20, 222, '564564565464564564', DATE '2026-09-02', 6, TRUE, TRUE, '1', '身份证', DATE '2026-09-25', 0, 2, '5464565', DATE '2026-09-26', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-17 10:12:01'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-17 10:12:01'::timestamptz, FALSE),
  (2, 'kasim', 1, FALSE, '标注团队', 'kk', '320102198808088818', '320102198808088818', '打发打发', NULL, NULL, '打发士大夫', 100, DATE '2026-09-10', NULL, 9, 0, '91330100MA2C8Y5U6D', DATE '2029-01-11', 9, TRUE, TRUE, NULL, '身份证', DATE '2026-09-11', 0, 0, NULL, DATE '2026-09-05', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-19 12:00:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-19 12:00:00'::timestamptz, FALSE),
  (3, '贵州言构', 1, FALSE, '', NULL, '', '', '', NULL, NULL, '', 0, DATE '1970-01-01', NULL, 0, 0, NULL, NULL, 13, FALSE, FALSE, NULL, '', DATE '1970-01-01', 2, 0, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 09:02:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 09:02:00'::timestamptz, FALSE),
  (4, '成都云标数据服务有限公司', 1, FALSE, '标注团队', '张云', '510124198203124525', '510124198203124525', '中国/四川省/成都市', NULL, NULL, '高新区天府三街 88 号', 500, DATE '2016-03-11', DATE '2023-04-02', 35, 0, '91510100MA6C7T2X3B', DATE '2031-05-12', 6, TRUE, TRUE, 'A', '', DATE '2029-08-01', 0, 120, 'KJ-2023-0412', NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-05-18 15:02:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-05-18 15:02:00'::timestamptz, FALSE),
  (5, '西安数联标注科技有限公司', 1, FALSE, '标注团队', '孙毅', '610103198507263518', '610103198507263518', '中国/陕西省/西安市', NULL, NULL, '雁塔区科技二路 5 号', 200, DATE '2018-07-20', DATE '2024-01-15', 18, 0, '91610100MA6U7T2X2X', DATE '2026-09-05', 6, TRUE, TRUE, 'B', '', DATE '2027-03-20', 0, 64, 'KJ-2024-0115', NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-11 09:40:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-11 09:40:00'::timestamptz, FALSE),
  (6, '黄敏（个人）', 2, FALSE, '技术外包', NULL, '', '', '中国/广东省/深圳市', NULL, NULL, '南山区科技园', 0, DATE '1970-01-01', DATE '2025-09-01', 6, 0, NULL, NULL, 1, FALSE, TRUE, '—', '身份证', DATE '2026-08-28', 0, 1, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, FALSE),
  (7, '马尼拉 BPO Data Services Inc.', 1, TRUE, '采集团队', 'R. Cruz', 'PAS-PH-E012345675', 'PAS-PH-E012345675', '菲律宾/NCR/马尼拉', NULL, NULL, 'Makati City', 0, DATE '2019-02-01', DATE '2026-02-10', 4, 0, 'PH2019BPQ000000088', DATE '2028-11-30', 13, FALSE, TRUE, '—', '护照', DATE '2030-01-10', 0, 45, 'KJ-2026-0210', NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, FALSE),
  (8, '言构技术公司', 1, FALSE, '', NULL, '', '', '', NULL, NULL, '', 0, DATE '1970-01-01', NULL, 0, 0, NULL, NULL, 13, FALSE, FALSE, NULL, '', DATE '1970-01-01', 2, 0, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:32:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:32:00'::timestamptz, FALSE),
  (9, '分手的方式地方333333', 1, FALSE, '', NULL, '', '', '', NULL, NULL, '', 0, DATE '1970-01-01', NULL, 0, 0, NULL, NULL, 13, FALSE, FALSE, NULL, '', DATE '1970-01-01', 2, 0, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:35:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:35:00'::timestamptz, FALSE),
  (10, 'kasim1', 1, FALSE, '', NULL, '', '', '', NULL, NULL, '', 0, DATE '1970-01-01', NULL, 0, 0, NULL, NULL, 13, FALSE, FALSE, NULL, '', DATE '1970-01-01', 2, 0, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:36:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:36:00'::timestamptz, FALSE),
  (11, 'TEST供应商（手动）', 1, FALSE, '', NULL, '', '', '', NULL, NULL, '', 0, DATE '1970-01-01', NULL, 0, 0, NULL, NULL, 13, FALSE, FALSE, NULL, '', DATE '1970-01-01', 1, 0, NULL, NULL, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 13:47:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 13:47:00'::timestamptz, FALSE),
  (12, '[UI测试]邀约侦察供应商', 1, FALSE, '标注团队', '[UI测试]法人甲', '440300199001010016', '440300199001010016', '广东省深圳市', NULL, NULL, '南山区科技园[UI测试]8栋', 100, DATE '2020-01-01', NULL, 50, 0, '91440300MA5K0U3T30', DATE '2030-12-31', 6, FALSE, FALSE, 'B', '身份证', DATE '2030-01-01', 0, 10, NULL, DATE '2026-12-31', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 14:40:00'::timestamptz, (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 14:40:00'::timestamptz, FALSE);

-- 框架协议签署日期 (2026-11-25 结算单模板刀): 有号的演示档补签署日, 成单前置闸 STL-0034 才放行
UPDATE sup_supplier SET agreement_signed_on = DATE '2024-06-01' WHERE id = 1;
-- 门户演示账号 s0002 的档 (e2e 结算全链成单前置: 号与签署日必填)
UPDATE sup_supplier SET agreement_no = 'KJ-2026-0002', agreement_signed_on = DATE '2026-03-01' WHERE id = 2;
UPDATE sup_supplier SET agreement_signed_on = DATE '2023-04-02' WHERE id = 4;
UPDATE sup_supplier SET agreement_signed_on = DATE '2024-01-15' WHERE id = 5;
UPDATE sup_supplier SET agreement_signed_on = DATE '2026-02-10' WHERE id = 7;

-- 复位发生在 Flyway 之后，已登记协议直接补进协议档案。
INSERT INTO sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default, legacy_origin)
SELECT id, agreement_no, agreement_signed_on,
       agreement_no IS NOT NULL AND agreement_signed_on IS NOT NULL, TRUE
  FROM sup_supplier
 WHERE agreement_no IS NOT NULL OR agreement_signed_on IS NOT NULL;

-- ---------- 联系人 ----------
-- user_id (BR-SUP-19「每人一系统账号」): L22 起 supplier self 白名单的 sid 权威解析链
--   (sup_contact.user_id → supplier_id), 演示供应商账号 yunbiao/sunyi/huangmin/cruz (非 s00xx
--   形状, 编号约定兜底解析不出) 按联系人姓名对号挂上; s00xx 形状账号由 SupplierScopeService
--   编号兜底覆盖, 不必挂。既有 dev 库等价数据值 UPDATE:
--   update sup_contact c set user_id = u.id from sys_user u
--     where (c.id, u.username) in ((5,'yunbiao'),(7,'sunyi'),(8,'huangmin'),(9,'cruz'));
INSERT INTO sup_contact (id, supplier_id, name, position, phone, email, contact_role, is_main,
    wechat, user_id, created_at, updated_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, '护甲', '', '13800000111', '', 1, TRUE, '', NULL, '2026-09-17 10:12:01'::timestamptz, '2026-09-17 10:12:01'::timestamptz, FALSE),
  (2, 1, '规划局和', '', '13800000112', '', 2, FALSE, '', NULL, '2026-09-17 10:12:01'::timestamptz, '2026-09-17 10:12:01'::timestamptz, FALSE),
  (3, 2, '1', '', '13333333333', '', 1, TRUE, '', NULL, '2026-09-19 12:00:00'::timestamptz, '2026-09-19 12:00:00'::timestamptz, FALSE),
  (4, 2, '2', '', '13322222222', '', 2, FALSE, '', NULL, '2026-09-19 12:00:00'::timestamptz, '2026-09-19 12:00:00'::timestamptz, FALSE),
  (5, 4, '张云', '总经理', '13800006677', 'zhang@ybdata.cn', 1, TRUE, 'zhangyun', (SELECT id FROM sys_user WHERE username='yunbiao' AND NOT deleted LIMIT 1), '2026-05-18 15:02:00'::timestamptz, '2026-05-18 15:02:00'::timestamptz, FALSE),
  (6, 4, '刘珊', '商务', '13900001122', 'liu@ybdata.cn', 2, FALSE, 'liushan', NULL, '2026-05-18 15:02:00'::timestamptz, '2026-05-18 15:02:00'::timestamptz, FALSE),
  (7, 5, '孙毅', '负责人', '13700008890', 'sun@shulian.cn', 1, TRUE, 'sunyi', (SELECT id FROM sys_user WHERE username='sunyi' AND NOT deleted LIMIT 1), '2026-06-11 09:40:00'::timestamptz, '2026-06-11 09:40:00'::timestamptz, FALSE),
  (8, 6, '黄敏', '本人', '13500002200', 'hm@qq.com', 1, TRUE, 'huangmin', (SELECT id FROM sys_user WHERE username='huangmin' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (9, 7, 'R. Cruz', 'Director', '13600003321', 'cruz@bpods.ph', 1, TRUE, '—', (SELECT id FROM sys_user WHERE username='cruz' AND NOT deleted LIMIT 1), '2026-06-01 00:00:00'::timestamptz, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (10, 12, '[UI测试]联系人甲', '', '13900000030', '', 1, TRUE, '', NULL, '2026-09-21 14:40:00'::timestamptz, '2026-09-21 14:40:00'::timestamptz, FALSE),
  (11, 12, '[UI测试]联系人乙', '', '13900000031', '', 2, FALSE, '', NULL, '2026-09-21 14:40:00'::timestamptz, '2026-09-21 14:40:00'::timestamptz, FALSE),
  (12, 5, '李欣', '商务', '13700008891', 'li@shulian.cn', 2, FALSE, '', NULL, '2026-06-11 09:40:00'::timestamptz, '2026-06-11 09:40:00'::timestamptz, FALSE),
  (13, 6, '黄蕾', '财务', '13500002201', 'huanglei@qq.com', 2, FALSE, '', NULL, '2026-06-01 00:00:00'::timestamptz, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (14, 7, 'M. Santos', 'Coordinator', '13600003322', 'santos@bpods.ph', 2, FALSE, '', NULL, '2026-06-01 00:00:00'::timestamptz, '2026-06-01 00:00:00'::timestamptz, FALSE);

-- ---------- 收款账户 (一对多 sup_bank_account) ----------
INSERT INTO sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc, account_name,
    is_default, created_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, '刚刚好结核杆菌', '564564560013', '4564645654', '规范化鼓风机', TRUE, '2026-09-17 10:12:01'::timestamptz, FALSE),
  (2, 2, '123', '332000000001', '111100000001', '33333', TRUE, '2026-09-19 12:00:00'::timestamptz, FALSE),
  (3, 4, '工商银行成都分行', '102651000123', '4402200000009981', '成都云标数据服务有限公司', TRUE, '2026-05-18 15:02:00'::timestamptz, FALSE),
  (8, 4, '招商银行成都分行', '308651000123', '7712000000003345', '成都云标数据服务有限公司', FALSE, '2026-05-18 15:02:00'::timestamptz, FALSE),
  (4, 5, '建设银行西安分行', '610651000222', '6210000000004432', '西安数联标注科技有限公司', TRUE, '2026-06-11 09:40:00'::timestamptz, FALSE),
  (5, 6, '招商银行深圳分行', '308584000033', '6225000000007788', '黄敏', TRUE, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (6, 7, 'BDO Unibank', '010010000044', '0023000000001190', 'BPO Data Services Inc.', TRUE, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (7, 12, '招商银行深圳分行', '308584000013', '7559000300001', '[UI测试]邀约侦察供应商', TRUE, '2026-09-21 14:40:00'::timestamptz, FALSE);

-- ---------- 材料文件 (size 存字节, 读侧 /1024 = mock KB) ----------
INSERT INTO sup_file (id, supplier_id, kind, name, size, uploaded_by, created_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, 'base', '刘1.jpg', 65696768, '管理员', '2026-09-17 10:12:01'::timestamptz, FALSE),
  (2, 1, 'license', '刘1.jpg', 65696768, '管理员', '2026-09-17 10:12:01'::timestamptz, FALSE),
  (3, 1, 'legalId', '刘1.jpg', 65696768, '管理员', '2026-09-17 10:12:01'::timestamptz, FALSE),
  (4, 1, 'credit', '刘1.jpg', 65696768, '管理员', '2026-09-17 10:12:01'::timestamptz, FALSE),
  (5, 2, 'base', '新建 Office Open XML 电子表格.xlsx', 5563392, '管理员', '2026-09-19 12:00:00'::timestamptz, FALSE),
  (6, 2, 'license', '新建 Office Open XML 电子表格.xlsx', 5563392, '管理员', '2026-09-19 12:00:00'::timestamptz, FALSE),
  (7, 2, 'legalId', '新建 Office Open XML 电子表格.xlsx', 5563392, '管理员', '2026-09-19 12:00:00'::timestamptz, FALSE),
  (8, 2, 'credit', '新建 Office Open XML 电子表格.xlsx', 5563392, '管理员', '2026-09-19 12:00:00'::timestamptz, FALSE),
  (9, 12, 'base', 'ui-test-logo.png', 71680, '管理员', '2026-09-21 14:40:00'::timestamptz, FALSE),
  (10, 12, 'license', 'ui-test-license.png', 71680, '管理员', '2026-09-21 14:40:00'::timestamptz, FALSE),
  (11, 12, 'legalId', 'ui-test-idcard.png', 71680, '管理员', '2026-09-21 14:40:00'::timestamptz, FALSE),
  (12, 12, 'legalId', 'ui-test-idcard.png', 71680, '管理员', '2026-09-21 14:40:00'::timestamptz, FALSE),
  (13, 12, 'credit', 'ui-test-credit.png', 71680, '管理员', '2026-09-21 14:40:00'::timestamptz, FALSE);

-- ---------- 经验/案例 ----------
INSERT INTO sup_exp (id, supplier_id, name, intro, party, scale, amount_wan, sort_no,
    created_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 4, '短视频内容审核标注', '日均 20 万条', '某短视频平台', '千万级', 320, 0, '2026-05-18 15:02:00'::timestamptz, FALSE);

-- ---------- 变更申请 (fields 照 mock 快照直存; payload 为后端内部快照, seed 置 {}) ----------
INSERT INTO sup_change_req (id, code, supplier_id, state, fields, payload, initiated_by,
    initiated_at, reviewed_by, reviewed_at, created_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (1, 'SRmuaprc44', 2, '已生效', '[{"k":"licenseExp","label":"营业执照有效期","from":"2026-09-11","to":"2029-01-11"}]'::jsonb, '{}'::jsonb, 'kasim', '2026-09-21 11:49:12'::timestamptz, '管理员', '2026-09-21 11:49:12'::timestamptz, '2026-09-21 11:49:12'::timestamptz, FALSE),
  (2, 'SRmuapdwpo', 2, '已生效', '[{"k":"type","label":"团队类型","from":"—","to":"企业"},{"k":"cat","label":"团队分类","from":"—","to":"标注团队"},{"k":"overseas","label":"overseas","from":"—","to":"false"},{"k":"legal","label":"法人姓名","from":"—","to":"kk"},{"k":"regAddr","label":"注册地址","from":"—","to":"打发打发"},{"k":"addrDetail","label":"详细地址","from":"—","to":"打发士大夫"},{"k":"capital","label":"注册资金（万）","from":"—","to":"100"},{"k":"foundedAt","label":"成立时间","from":"—","to":"2026-09-10"},{"k":"lastRevenue","label":"上年度营收","from":"—","to":"0"},{"k":"revShare","label":"revShare","from":"—","to":"9"},{"k":"people","label":"人数","from":"—","to":"0"},{"k":"status","label":"status","from":"待供应商完善","to":"启用"},{"k":"usci","label":"统一社会信用代码","from":"—","to":"123"},{"k":"licenseExp","label":"营业执照有效期","from":"—","to":"2026-09-11"},{"k":"special","label":"special","from":"—","to":"true"},{"k":"taxRate","label":"开票税点","from":"—","to":"9%"},{"k":"agreement","label":"agreement","from":"—","to":"true"},{"k":"legalIdNo","label":"法人身份证号","from":"—","to":"321"},{"k":"idType","label":"负责人证件类型","from":"—","to":"身份证"},{"k":"idExp","label":"负责人证件有效期","from":"—","to":"2026-09-11"},{"k":"creditExp","label":"creditExp","from":"—","to":"2026-09-05"},{"k":"bases","label":"基地展示（附件）","from":"无","to":"新建 Office Open XML 电子表格.xlsx"},{"k":"licenseFiles","label":"营业执照（附件）","from":"无","to":"新建 Office Open XML 电子表格.xlsx"},{"k":"legalIdFiles","label":"法人身份证（附件）","from":"无","to":"新建 Office Open XML 电子表格.xlsx"},{"k":"creditFiles","label":"信用报告（附件）","from":"无","to":"新建 Office Open XML 电子表格.xlsx"},{"k":"otherFiles","label":"其他证件（附件）","from":"无","to":"无"},{"k":"taxFiles","label":"完税凭证（附件）","from":"无","to":"无"},{"k":"contacts","label":"联系人","from":"0 位","to":"2 位"},{"k":"accounts.bank","label":"收款账户 · 收款银行","from":"—","to":"123"},{"k":"accounts.bankNo","label":"收款账户 · 银行行号","from":"—","to":"332"},{"k":"accounts.acct","label":"收款账户 · 收款人账号","from":"—","to":"1111"},{"k":"accounts.holder","label":"收款账户 · 开户名","from":"—","to":"33333"}]'::jsonb, '{}'::jsonb, 'kasim', '2026-09-21 11:43:19'::timestamptz, '管理员', '2026-09-21 11:43:19'::timestamptz, '2026-09-21 11:43:19'::timestamptz, FALSE),
  (3, 'SRmuawappa', 12, '已生效', '[{"k":"type","label":"团队类型","from":"—","to":"企业"},{"k":"cat","label":"团队分类","from":"—","to":"标注团队"},{"k":"overseas","label":"overseas","from":"—","to":"false"},{"k":"legal","label":"法人姓名","from":"—","to":"[UI测试]法人甲"},{"k":"regAddr","label":"注册地址","from":"—","to":"广东省深圳市"},{"k":"addrDetail","label":"详细地址","from":"—","to":"南山区科技园[UI测试]8栋"},{"k":"capital","label":"注册资金（万）","from":"—","to":"100"},{"k":"foundedAt","label":"成立时间","from":"—","to":"2020-01-01"},{"k":"lastRevenue","label":"上年度营收","from":"—","to":"0"},{"k":"revShare","label":"revShare","from":"—","to":"50%"},{"k":"people","label":"人数","from":"—","to":"10"},{"k":"status","label":"status","from":"待供应商完善","to":"启用"},{"k":"usci","label":"统一社会信用代码","from":"—","to":"91440300MA5K0U3T30"},{"k":"licenseExp","label":"营业执照有效期","from":"—","to":"2030-12-31"},{"k":"special","label":"special","from":"—","to":"false"},{"k":"taxRate","label":"开票税点","from":"—","to":"6%"},{"k":"agreement","label":"agreement","from":"—","to":"false"},{"k":"credit","label":"纳税信用级别","from":"—","to":"B"},{"k":"legalIdNo","label":"法人身份证号","from":"—","to":"440300199001010000"},{"k":"idType","label":"负责人证件类型","from":"—","to":"身份证"},{"k":"idExp","label":"负责人证件有效期","from":"—","to":"2030-01-01"},{"k":"creditExp","label":"creditExp","from":"—","to":"2026-12-31"},{"k":"bases","label":"基地展示（附件）","from":"无","to":"ui-test-logo.png"},{"k":"licenseFiles","label":"营业执照（附件）","from":"无","to":"ui-test-license.png"},{"k":"legalIdFiles","label":"法人身份证（附件）","from":"无","to":"ui-test-idcard.png、ui-test-idcard.png"},{"k":"creditFiles","label":"信用报告（附件）","from":"无","to":"ui-test-credit.png"},{"k":"otherFiles","label":"其他证件（附件）","from":"无","to":"无"},{"k":"taxFiles","label":"完税凭证（附件）","from":"无","to":"无"},{"k":"contacts","label":"联系人","from":"0 位","to":"2 位"},{"k":"accounts.bank","label":"收款账户 · 收款银行","from":"—","to":"招商银行深圳分行"},{"k":"accounts.bankNo","label":"收款账户 · 银行行号","from":"—","to":"308584000013"},{"k":"accounts.acct","label":"收款账户 · 收款人账号","from":"—","to":"7559000300001"},{"k":"accounts.holder","label":"收款账户 · 开户名","from":"—","to":"[UI测试]邀约侦察供应商"}]'::jsonb, '{}'::jsonb, '[UI测试]邀约侦察供应商', '2026-09-21 14:52:52'::timestamptz, '管理员', '2026-09-21 14:52:52'::timestamptz, '2026-09-21 14:52:52'::timestamptz, FALSE);

-- ---------- 留痕 (who → sys_user 反查; 读侧倒序) ----------
INSERT INTO sup_change_log (id, supplier_id, field_key, old_value, new_value, created_by, created_at)
OVERRIDING SYSTEM VALUE VALUES
  (1, 1, '创建', '—', '新增供应商', (SELECT id FROM sys_user WHERE username='supseed_901' AND NOT deleted LIMIT 1), '2026-09-17 10:12:01'::timestamptz),
  (2, 2, '营业执照有效期', '2026-09-11', '2029-01-11', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:57:16'::timestamptz),
  (3, 2, '信息变更申请', 'SRmuaprc44', '商务确认生效，1 个字段', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:57:16'::timestamptz),
  (4, 2, '团队类型', '—', '企业', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (5, 2, '团队分类', '—', '标注团队', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (6, 2, 'overseas', '—', 'false', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (7, 2, '法人姓名', '—', 'kk', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (8, 2, '注册地址', '—', '打发打发', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (9, 2, '详细地址', '—', '打发士大夫', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (10, 2, '注册资金（万）', '—', '100', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (11, 2, '成立时间', '—', '2026-09-10', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (12, 2, '上年度营收', '—', '0', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (13, 2, 'revShare', '—', '9', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (14, 2, '人数', '—', '0', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (15, 2, 'status', '待供应商完善', '启用', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (16, 2, '统一社会信用代码', '—', '123', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (17, 2, '营业执照有效期', '—', '2026-09-11', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (18, 2, 'special', '—', 'true', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (19, 2, '开票税点', '—', '9%', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (20, 2, 'agreement', '—', 'true', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (21, 2, '法人身份证号', '—', '321', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (22, 2, '负责人证件类型', '—', '身份证', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (23, 2, '负责人证件有效期', '—', '2026-09-11', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (24, 2, 'creditExp', '—', '2026-09-05', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (25, 2, '基地展示（附件）', '无', '新建 Office Open XML 电子表格.xlsx', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (26, 2, '营业执照（附件）', '无', '新建 Office Open XML 电子表格.xlsx', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (27, 2, '法人身份证（附件）', '无', '新建 Office Open XML 电子表格.xlsx', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (28, 2, '信用报告（附件）', '无', '新建 Office Open XML 电子表格.xlsx', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (29, 2, '其他证件（附件）', '无', '无', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (30, 2, '完税凭证（附件）', '无', '无', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (31, 2, '联系人', '0 位', '2 位', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (32, 2, '收款账户 · 收款银行', '—', '123', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (33, 2, '收款账户 · 银行行号', '—', '332', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (34, 2, '收款账户 · 收款人账号', '—', '1111', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (35, 2, '收款账户 · 开户名', '—', '33333', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (36, 2, '状态', '待供应商完善', '启用', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (37, 2, '信息变更申请', 'SRmuapdwpo', '商务确认生效，32 个字段', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 11:46:30'::timestamptz),
  (38, 2, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-19 12:00:00'::timestamptz),
  (39, 3, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 09:02:00'::timestamptz),
  (40, 4, '开票税点', '3%', '6%', (SELECT id FROM sys_user WHERE username='supseed_903' AND NOT deleted LIMIT 1), '2026-07-02 10:21:00'::timestamptz),
  (41, 4, '收款账户', '—', '新增招商银行账户', (SELECT id FROM sys_user WHERE username='supseed_903' AND NOT deleted LIMIT 1), '2026-05-18 15:02:00'::timestamptz),
  (42, 5, '状态', '停用', '启用', (SELECT id FROM sys_user WHERE username='supseed_903' AND NOT deleted LIMIT 1), '2026-06-11 09:40:00'::timestamptz),
  (43, 8, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:32:00'::timestamptz),
  (44, 9, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:35:00'::timestamptz),
  (45, 10, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-20 17:36:00'::timestamptz),
  (46, 11, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 13:47:00'::timestamptz),
  (47, 12, '团队类型', '—', '企业', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (48, 12, '团队分类', '—', '标注团队', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (49, 12, 'overseas', '—', 'false', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (50, 12, '法人姓名', '—', '[UI测试]法人甲', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (51, 12, '注册地址', '—', '广东省深圳市', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (52, 12, '详细地址', '—', '南山区科技园[UI测试]8栋', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (53, 12, '注册资金（万）', '—', '100', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (54, 12, '成立时间', '—', '2020-01-01', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (55, 12, '上年度营收', '—', '0', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (56, 12, 'revShare', '—', '50%', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (57, 12, '人数', '—', '10', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (58, 12, 'status', '待供应商完善', '启用', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (59, 12, '统一社会信用代码', '—', '91440300MA5K0U3T30', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (60, 12, '营业执照有效期', '—', '2030-12-31', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (61, 12, 'special', '—', 'false', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (62, 12, '开票税点', '—', '6%', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (63, 12, 'agreement', '—', 'false', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (64, 12, '纳税信用级别', '—', 'B', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (65, 12, '法人身份证号', '—', '440300199001010000', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (66, 12, '负责人证件类型', '—', '身份证', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (67, 12, '负责人证件有效期', '—', '2030-01-01', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (68, 12, 'creditExp', '—', '2026-12-31', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (69, 12, '基地展示（附件）', '无', 'ui-test-logo.png', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (70, 12, '营业执照（附件）', '无', 'ui-test-license.png', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (71, 12, '法人身份证（附件）', '无', 'ui-test-idcard.png、ui-test-idcard.png', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (72, 12, '信用报告（附件）', '无', 'ui-test-credit.png', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (73, 12, '其他证件（附件）', '无', '无', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (74, 12, '完税凭证（附件）', '无', '无', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (75, 12, '联系人', '0 位', '2 位', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (76, 12, '收款账户 · 收款银行', '—', '招商银行深圳分行', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (77, 12, '收款账户 · 银行行号', '—', '308584000013', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (78, 12, '收款账户 · 收款人账号', '—', '7559000300001', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (79, 12, '收款账户 · 开户名', '—', '[UI测试]邀约侦察供应商', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (80, 12, '状态', '待供应商完善', '启用', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (81, 12, '信息变更申请', 'SRmuawappa', '商务确认生效，33 个字段', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 15:01:51'::timestamptz),
  (82, 12, '创建', '—', '邀请建号，等待供应商自行完善主档', (SELECT id FROM sys_user WHERE username='supseed_902' AND NOT deleted LIMIT 1), '2026-09-21 14:40:00'::timestamptz);

-- ---------- 扩展载体 (tags; 仅非空档建行) ----------
INSERT INTO sys_field_data (biz_id, biz_object, data, created_at, deleted)
OVERRIDING SYSTEM VALUE VALUES
  (4, 'supplier', '{"tags":["图像标注","点云标注","中文","24h 排班"]}'::jsonb, '2026-05-18 15:02:00'::timestamptz, FALSE),
  (5, 'supplier', '{"tags":["语音转写","方言","夜班"]}'::jsonb, '2026-06-11 09:40:00'::timestamptz, FALSE),
  (6, 'supplier', '{"tags":["算法外包","英文"]}'::jsonb, '2026-06-01 00:00:00'::timestamptz, FALSE),
  (7, 'supplier', '{"tags":["英文","东南亚语种","数据采集"]}'::jsonb, '2026-06-01 00:00:00'::timestamptz, FALSE);

-- ---------- 复位 identity 序列 (显式 id 不推进序列, 不复位则首个邀约 insert 撞主键) ----------
SELECT setval(pg_get_serial_sequence('sup_supplier','id'), GREATEST((SELECT MAX(id) FROM sup_supplier), 1));
SELECT setval(pg_get_serial_sequence('sup_contact','id'), GREATEST((SELECT MAX(id) FROM sup_contact), 1));
SELECT setval(pg_get_serial_sequence('sup_bank_account','id'), GREATEST((SELECT MAX(id) FROM sup_bank_account), 1));
SELECT setval(pg_get_serial_sequence('sup_file','id'), GREATEST((SELECT MAX(id) FROM sup_file), 1));
SELECT setval(pg_get_serial_sequence('sup_exp','id'), GREATEST((SELECT MAX(id) FROM sup_exp), 1));
SELECT setval(pg_get_serial_sequence('sup_change_req','id'), GREATEST((SELECT MAX(id) FROM sup_change_req), 1));
SELECT setval(pg_get_serial_sequence('sup_change_log','id'), GREATEST((SELECT MAX(id) FROM sup_change_log), 1));

COMMIT;

-- =====================================================================
-- V178__owner_invariants_data_fix.sql — 客户/项目负责人数据治理 (2026-10-29 grilling 拍板):
--   负责人列全部是 NOT NULL DEFAULT '' (V33), DB 层空值合法 → 历史手录与 seed 重放都
--   能造出「客户无商务 / 项目无负责人」的脏数据; 服务端 CUS-0011 / PRJ-0016~0019 已
--   三端同闸, 但绕过应用的写库路径 (seed / 导入 / 手工 SQL) 无闸。本迁移四段:
--   ① 清槽1 (oa-dev) 特定垃圾行 —— 按 code+name 精确定位 (btrim 兜空白), 其它库
--      不命中即 no-op: 客户 df(C001) / 放假放假(12) 连开票/合同子行; 项目 睡觉睡觉
--      (project-20261027-1) 与 RD1/RD2 连 rd_non_dev 工时 (2026-10-29 拍板: 研发项目
--      一并删除, 口径 = 项目必属客户)。*_log 审计行按红线保留, 不随主行删。
--   ② 回填 oa-dev 六个真人手录缺负责人项目 (被发票/定价/结算/日报引用, 只能补齐):
--      全部挂「杭州数典科技有限公司」, 商务 = 樊静雯, 项目负责人 = 创建人
--      (许宏吉: P2026-041/038/022, 于晖: P2026-030/047/015)。
--   ③ 跨库兜底自愈 (不区分 deleted, CHECK 罩全表): 客户商务池空 → 「管理员」;
--      无主项目挂「内部项目」客户 (缺则建); 项目商务空 → 先抄所属客户池首位
--      (V33 同款), 抄不出 → 「管理员」; 项目负责人空 → 先从 pms 还原 pm, 再兜底
--      「管理员」; created_by NULL → admin。
--   ④ 钉死不变量: prj_project.customer_id SET NOT NULL + 三道负责人非空 CHECK。
--      此后 seed 漏列 / 导入漏填 / 手写 SQL 一律当场炸错, 不再静默污染。
--   幂等: UPDATE 全带现值谓词, 重放零变化; DELETE 按 code+name 命中制。
-- =====================================================================

-- ---------- ① 垃圾行清除 (先子后主; 命中制, 其它库不命中即 no-op) ----------
-- *_log 是 append-only 审计表 (check-standards 红线): 被删垃圾行的历史日志**故意保留**,
-- 孤儿日志按 id 找父行不可达, 无害且留痕
DELETE FROM rd_non_dev WHERE project_id IN (
    SELECT id FROM prj_project
     WHERE (code = 'project-20261027-1' AND btrim(name) = '睡觉睡觉')
        OR (code IN ('RD1', 'RD2') AND btrim(name) IN ('多模态标注引擎', '点云自动预标注')));
DELETE FROM prj_project
 WHERE (code = 'project-20261027-1' AND btrim(name) = '睡觉睡觉')
    OR (code IN ('RD1', 'RD2') AND btrim(name) IN ('多模态标注引擎', '点云自动预标注'));

DELETE FROM cus_customer_invoice WHERE customer_id IN (
    SELECT id FROM cus_customer
     WHERE (code = 'C001' AND btrim(name) = 'df') OR (code = '12' AND btrim(name) = '放假放假'));
DELETE FROM cus_contract WHERE customer_id IN (
    SELECT id FROM cus_customer
     WHERE (code = 'C001' AND btrim(name) = 'df') OR (code = '12' AND btrim(name) = '放假放假'));
DELETE FROM cus_customer
 WHERE (code = 'C001' AND btrim(name) = 'df') OR (code = '12' AND btrim(name) = '放假放假');

-- ---------- ② 六个真人项目回填 (挂数典 / 樊静雯 / 创建人; 幂等谓词 = 仍缺才补) ----------
UPDATE prj_project
   SET customer_id = (SELECT c.id FROM cus_customer c
                       WHERE c.name = '杭州数典科技有限公司' AND c.deleted = FALSE LIMIT 1),
       biz_owner   = '樊静雯',
       biz_owners  = '["樊静雯"]'::jsonb
 WHERE code IN ('P2026-041', 'P2026-038', 'P2026-030', 'P2026-047', 'P2026-022', 'P2026-015')
   AND customer_id IS NULL
   AND EXISTS (SELECT 1 FROM cus_customer c
               WHERE c.name = '杭州数典科技有限公司' AND c.deleted = FALSE);

UPDATE prj_project SET pm = '许宏吉', pms = '["许宏吉"]'::jsonb
 WHERE code IN ('P2026-041', 'P2026-038', 'P2026-022')
   AND (pm IS NULL OR btrim(pm) = '' OR pms = '[]'::jsonb);
UPDATE prj_project SET pm = '于晖', pms = '["于晖"]'::jsonb
 WHERE code IN ('P2026-030', 'P2026-047', 'P2026-015')
   AND (pm IS NULL OR btrim(pm) = '' OR pms = '[]'::jsonb);

-- ---------- ③ 跨库兜底自愈 (CHECK 罩全表, 谓词不带 deleted) ----------
-- ③a 客户商务池空 → 管理员
UPDATE cus_customer SET biz_owners = '管理员', biz_owner = '管理员'
 WHERE btrim(COALESCE(biz_owners, '')) = '' OR btrim(COALESCE(biz_owner, '')) = '';

-- ③b 内部项目客户 (仅当存在无主项目时建)
INSERT INTO cus_customer (name, code, short_name, contact_name, contact_phone, industry, status,
                          remark, biz_owners, biz_owner, created_by, created_at, updated_by, updated_at, deleted)
SELECT '内部项目', 'INTERNAL', '内部项目', '', '', '', 0, '无主项目兜底归属 (V178 自愈建)',
       '管理员', '管理员',
       COALESCE((SELECT u.id FROM sys_user u WHERE u.username = 'admin' AND u.deleted = FALSE LIMIT 1), 1),
       now(),
       COALESCE((SELECT u.id FROM sys_user u WHERE u.username = 'admin' AND u.deleted = FALSE LIMIT 1), 1),
       now(), FALSE
WHERE EXISTS (SELECT 1 FROM prj_project WHERE customer_id IS NULL)
  AND NOT EXISTS (SELECT 1 FROM cus_customer WHERE code = 'INTERNAL' AND deleted = FALSE);

-- ③c 无主项目 → 内部项目 (③b 保证此时客户已在)
UPDATE prj_project
   SET customer_id = (SELECT c.id FROM cus_customer c
                       WHERE c.code = 'INTERNAL' AND c.deleted = FALSE LIMIT 1)
 WHERE customer_id IS NULL;

-- ③d 项目商务空 → 抄所属客户池首位 (V33 同款); 抄不出 → 管理员
UPDATE prj_project p
   SET biz_owners = jsonb_build_array(btrim(split_part(c.biz_owners, ',', 1))),
       biz_owner  = btrim(split_part(c.biz_owners, ',', 1))
  FROM cus_customer c
 WHERE p.customer_id = c.id
   AND (p.biz_owners = '[]'::jsonb OR btrim(COALESCE(p.biz_owner, '')) = '')
   AND btrim(COALESCE(c.biz_owners, '')) <> '';
UPDATE prj_project SET biz_owners = '["管理员"]'::jsonb, biz_owner = '管理员'
 WHERE biz_owners = '[]'::jsonb OR btrim(COALESCE(biz_owner, '')) = '';

-- ③e 项目负责人空 → 先从 pms 还原 pm, 再兜底管理员 (顺带抹 seed 拼接串脏形态)
UPDATE prj_project SET pm = (SELECT string_agg(v, '') FROM jsonb_array_elements_text(pms) AS t(v))
 WHERE btrim(COALESCE(pm, '')) = '' AND pms <> '[]'::jsonb;
UPDATE prj_project SET pms = '["管理员"]'::jsonb, pm = '管理员'
 WHERE pms = '[]'::jsonb OR btrim(COALESCE(pm, '')) = '';

-- ③f 导入批 created_by → admin
UPDATE prj_project
   SET created_by = COALESCE((SELECT u.id FROM sys_user u
                               WHERE u.username = 'admin' AND u.deleted = FALSE LIMIT 1), 1)
 WHERE created_by IS NULL;

-- ---------- ④ 钉死不变量 ----------
ALTER TABLE prj_project ALTER COLUMN customer_id SET NOT NULL;
ALTER TABLE cus_customer
    ADD CONSTRAINT ck_cus_customer_biz_owner_required
    CHECK (btrim(biz_owners) <> '' AND btrim(biz_owner) <> '');
ALTER TABLE prj_project
    ADD CONSTRAINT ck_prj_project_pm_required
    CHECK (jsonb_array_length(pms) > 0 AND btrim(COALESCE(pm, '')) <> '');
ALTER TABLE prj_project
    ADD CONSTRAINT ck_prj_project_biz_owner_required
    CHECK (jsonb_array_length(biz_owners) > 0 AND btrim(COALESCE(biz_owner, '')) <> '');
COMMENT ON CONSTRAINT ck_cus_customer_biz_owner_required ON cus_customer IS
    '商务负责人必填 (2026-10-29 数据治理; 服务端 CUS-0011 同口径, 此处钉到库层防绕过)';
COMMENT ON CONSTRAINT ck_prj_project_pm_required ON prj_project IS
    '项目负责人必填 (2026-10-29 数据治理; 服务端 PRJ-0016 同口径, pms 权威 pm 兼容格)';
COMMENT ON CONSTRAINT ck_prj_project_biz_owner_required ON prj_project IS
    '商务负责人必填且须属客户池 (2026-10-29 数据治理; 服务端 PRJ-0017/0018 同口径)';

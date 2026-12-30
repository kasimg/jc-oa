-- =====================================================================
-- db/seed/flow.sql — 自定义流程域演示数据 (D-flow 验收用, 非 migration)
--   性质: 业务 seed 禁进 flyway 目录, 落 db/seed/ 由各 D unit 自行装载。
--   幂等: 先 DELETE 本域四表再 INSERT, 可反复执行;
--         identity 表显式 id 一律 OVERRIDING SYSTEM VALUE (D-proj 坑) + setval。
--   数据源: 与前端 src/data/flows.ts FLOW_TYPES 八类/FLOW_INSTS[0] 逐字同源
--         (2026-09-22 快照); nodes/fields JSONB 直存前端形状 (契约 §0/§1)。
--   口径: flow_form.status 0 启用 1 停用 (FM-SEAL 被用印申请取代 → 停用);
--         在途单 FA-TRIP-08874267 current_seq=1 (mock cur=0, 1基+1) 且无留痕行
--         (mock steps:[]); initiated_by 悬空容忍 (子查询无账号落 NULL, 读侧 by="")。
--   装载 (工作库 oa_copy_wflow / 主库 oa_copy, 契约 §0):
--     psql ... -f db/seed/flow.sql   或 JDBC 装载法 (契约 auth.md §4.1)
-- =====================================================================

SET TIME ZONE 'Asia/Shanghai';

BEGIN;

-- ---------- 清空演示单 (先子表后主表)。只清八类演示单 —— 迁移种的业务单
--          (V55 资产四单/V71 归还) 不归 seed 管, 全量 DELETE 会把它们抹掉且
--          迁移不会重跑, 一次性丢单 (2026-10-20 归还流冒烟实撞) ----------
DELETE FROM flow_record;
DELETE FROM flow_instance WHERE form_code IN ('FM-SEAL','FM-BUY','FM-TRIP','FM-BIZ-SUPPLY','FM-BIZ-RES','FM-BIZ-SEAL','FM-BIZ-FIX','FM-BIZ-HC');
DELETE FROM flow_def WHERE form_id IN (SELECT id FROM flow_form WHERE code IN ('FM-SEAL','FM-BUY','FM-TRIP','FM-BIZ-SUPPLY','FM-BIZ-RES','FM-BIZ-SEAL','FM-BIZ-FIX','FM-BIZ-HC'));
DELETE FROM flow_form WHERE code IN ('FM-SEAL','FM-BUY','FM-TRIP','FM-BIZ-SUPPLY','FM-BIZ-RES','FM-BIZ-SEAL','FM-BIZ-FIX','FM-BIZ-HC');

-- ---------- 八类审批模板 (id 走序列不自派: V55/V71 迁移行已占小 id,
--          新库首灌撞 pkey 2026-10-20 实撞; 跨表引用一律 code 子查询) ----------
INSERT INTO flow_form (code, name, description, fields, status, created_at, updated_at, deleted)
VALUES
('FM-SEAL', '用章申请', '合同、投标、证明类文件用印。用完的原件扫描件请回传到本单附件（已由「用印申请」取代 —— 那张单批完会自动进用印台账）',
 '[{"key":"sealType","label":"印章类型","type":"单选","req":true,"opts":"公章,合同章,财务章,法人章"},{"key":"docName","label":"用印文件名称","type":"文本","req":true},{"key":"copies","label":"份数","type":"数字","req":true},{"key":"useAt","label":"用印日期","type":"日期","req":true},{"key":"reason","label":"用印事由","type":"多行","req":true},{"key":"files","label":"待用印文件","type":"附件","req":false}]',
 1, now(), now(), FALSE),
('FM-BUY', '采购申请', '办公与生产物资采购。金额 ≥ 5000 元要多走一道总经办审批',
 '[{"key":"cat","label":"采购类别","type":"单选","req":true,"opts":"办公用品,IT 设备,生产物资,服务采购,其他"},{"key":"item","label":"采购内容","type":"文本","req":true},{"key":"amount","label":"预估金额（元）","type":"金额","req":true},{"key":"needAt","label":"期望到货日期","type":"日期","req":true},{"key":"reason","label":"采购理由","type":"多行","req":true},{"key":"files","label":"报价单 / 比价材料","type":"附件","req":false}]',
 0, now(), now(), FALSE),
('FM-TRIP', '出差申请', '出差前提交。回来后的费用走「报销管理」，两件事不合并 —— 报销要挂发票与付款',
 '[{"key":"city","label":"出差地点","type":"文本","req":true},{"key":"range","label":"出差起止","type":"日期区间","req":true},{"key":"peer","label":"同行人员","type":"文本","req":false},{"key":"budget","label":"预计费用（元）","type":"金额","req":false},{"key":"reason","label":"出差事由","type":"多行","req":true}]',
 0, now(), now(), FALSE),
('FM-BIZ-SUPPLY', '物资领用申请', '办公用品、劳保、IT 配件的领用。批完自动出库，库存照旧由流水累加算出',
 '[{"key":"itemId","label":"领用物品","type":"物品","req":true},{"key":"qty","label":"数量","type":"数字","req":true},{"key":"use","label":"用途","type":"多行","req":true}]',
 0, now(), now(), FALSE),
('FM-BIZ-RES', '用车 / 会议室申请', '批完自动占用该资源的时段。审批那一刻会再查一次冲突 —— 撞了就不让过',
 '[{"key":"resId","label":"资源","type":"资源","req":true},{"key":"date","label":"使用日期","type":"日期","req":true},{"key":"start","label":"开始时间","type":"时间","req":true},{"key":"end","label":"结束时间","type":"时间","req":true},{"key":"title","label":"事由","type":"文本","req":true},{"key":"reason","label":"备注","type":"多行","req":false}]',
 0, now(), now(), FALSE),
('FM-BIZ-SEAL', '用印申请', '批完自动进用印台账。公章 / 合同章 / 法人章的原件必须回传，台账会一直催',
 '[{"key":"sealType","label":"印章","type":"印章","req":true},{"key":"docName","label":"用印文件名称","type":"文本","req":true},{"key":"copies","label":"份数","type":"数字","req":true},{"key":"useAt","label":"用印日期","type":"日期","req":true},{"key":"reason","label":"用印事由","type":"多行","req":true},{"key":"files","label":"待用印文件","type":"附件","req":false}]',
 0, now(), now(), FALSE),
('FM-BIZ-HC', '用人需求申请', '部门提出用人需求。批完自动开出招聘职位，编制数由本单锁定，人事改不了',
 '[{"key":"dept","label":"用人部门","type":"部门","req":true},{"key":"job","label":"招聘职位名称","type":"文本","req":true},{"key":"postId","label":"对应岗位","type":"岗位","req":false},{"key":"headcount","label":"需求人数","type":"数字","req":true},{"key":"needType","label":"需求类型","type":"单选","req":true,"opts":"新增编制,离职替补,业务扩张,项目临时"},{"key":"wantOn","label":"期望到岗日期","type":"日期","req":true},{"key":"reason","label":"需求理由","type":"多行","req":true},{"key":"jd","label":"岗位职责 JD","type":"多行","req":false}]',
 0, now(), now(), FALSE),
('FM-BIZ-FIX', '补卡申请', '忘打卡、设备故障、外勤没信号都用它。批完由人事那一步直接补进打卡记录',
 '[{"key":"date","label":"哪一天","type":"日期","req":true},{"key":"kind","label":"补哪一次","type":"单选","req":true,"opts":"上班,下班"},{"key":"time","label":"实际时间","type":"时间","req":true},{"key":"why","label":"为什么没打上","type":"多行","req":true}]',
 0, now(), now(), FALSE);

-- ---------- 流程定义 (版本照 mock: SEAL v5 / BUY v3 / 其余 v1; 保存即升版 append-only) ----------
INSERT INTO flow_def (form_id, version, nodes, created_at)
VALUES
((SELECT id FROM flow_form WHERE code = 'FM-SEAL'), 5,
 '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内 + 企微"},{"n":"总经办审批","who":{"kind":"role","val":"gm"},"mode":"single","act":"通过 / 驳回","when":{"field":"sealType","op":"in","val":"公章,法人章"},"notify":"站内 + 企微"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BUY'), 3,
 '[{"n":"财务审核","who":{"kind":"role","val":"finance"},"mode":"single","act":"通过 / 驳回","notify":"站内 + 企微"},{"n":"总经办审批","who":{"kind":"role","val":"gm"},"mode":"single","act":"通过 / 驳回","when":{"field":"amount","op":">=","val":"5000"},"notify":"站内 + 企微"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-TRIP'), 1,
 '[{"n":"部门负责人审批","who":{"kind":"role","val":"pdirector"},"mode":"single","act":"通过 / 驳回","notify":"站内"},{"n":"人事备案","who":{"kind":"role","val":"hr"},"mode":"single","act":"仅通过","notify":"站内"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BIZ-SUPPLY'), 1,
 '[{"n":"部门负责人审批","who":{"kind":"leader"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内"},{"n":"行政出库","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内 + 企微"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BIZ-RES'), 1,
 '[{"n":"行政安排","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","sla":8,"notify":"站内"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BIZ-SEAL'), 1,
 '[{"n":"总经办审批","who":{"kind":"role","val":"gm"},"mode":"single","act":"通过 / 驳回","when":{"field":"sealType","op":"in","val":"公章,法人章"},"sla":24,"notify":"站内 + 企微"},{"n":"行政登记用印","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BIZ-HC'), 1,
 '[{"n":"部门负责人审批","who":{"kind":"leader"},"mode":"single","act":"通过 / 驳回","sla":48,"notify":"站内"},{"n":"分管领导审批","who":{"kind":"role","val":"pdirector"},"mode":"single","act":"通过 / 驳回","sla":48,"notify":"站内"},{"n":"总经办审批","who":{"kind":"role","val":"gm"},"mode":"single","act":"通过 / 驳回","when":{"field":"needType","op":"in","val":"新增编制,业务扩张"},"sla":72,"notify":"站内 + 企微"},{"n":"人事开招","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内"}]',
 now()),
((SELECT id FROM flow_form WHERE code = 'FM-BIZ-FIX'), 1,
 '[{"n":"部门负责人确认","who":{"kind":"leader"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内"},{"n":"人事补卡","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","sla":24,"notify":"站内"}]',
 now());

-- ---------- 在途实例 (mock FLOW_INSTS[0] 逐字; 无留痕行 = steps[]) ----------
INSERT INTO flow_instance (code, form_id, form_code, form_name, def_version, nodes,
    node_approvers, node_passed, data, title, status, current_seq, reject_reason,
    initiated_by, initiator_name, created_at, updated_at, deleted)
VALUES
('FA-TRIP-08874267',
 (SELECT id FROM flow_form WHERE code = 'FM-TRIP'),
 'FM-TRIP', '出差申请', 1,
 '[{"n":"部门负责人审批","who":{"kind":"role","val":"pdirector"},"mode":"single","act":"通过 / 驳回","notify":"站内"},{"n":"人事备案","who":{"kind":"role","val":"hr"},"mode":"single","act":"仅通过","notify":"站内"}]',
 '[]', '[]',
 '{"city":"肇庆","peer":"无","range":"2026-09-12~2026-09-26","budget":3000,"reason":"肇庆基地后续规划与调整"}',
 '出差申请', 0, 1, NULL,
 (SELECT id FROM sys_user WHERE username = 'lianfeifei'),
 '练菲菲', '2026-09-17 09:28:49', '2026-09-17 09:28:49', FALSE);

-- ---------- identity 序列复位 (显式 id 后续写不撞 PK) ----------
SELECT setval(pg_get_serial_sequence('flow_form','id'), GREATEST((SELECT MAX(id) FROM flow_form), 1));
SELECT setval(pg_get_serial_sequence('flow_def','id'), GREATEST((SELECT MAX(id) FROM flow_def), 1));
SELECT setval(pg_get_serial_sequence('flow_instance','id'), GREATEST((SELECT MAX(id) FROM flow_instance), 1));
SELECT setval(pg_get_serial_sequence('flow_record','id'), GREATEST((SELECT MAX(id) FROM flow_record), 1));

COMMIT;

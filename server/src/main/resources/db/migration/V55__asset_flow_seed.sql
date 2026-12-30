-- V52 (AB6, 批次8 资产四张申请单): 真轨 seed 四张 flow_form + 四个 flow_def (def.hooks 预配)
--   钩子机制首批真实消费者: 四单批完(approved)由钩子 bean 落台账流转 (+维修单再记维修记录),
--   挂调语义 = HookInvoker 同事务, 钩子抛错 = 审批整体回滚 (FlowHook 接口即白名单)。
--   幂等只增: 按 code / (form_id,version) NOT EXISTS 判, 重放零行不重复;
--   code 常量双端注释互指: server FlowConstants.FORM_ASSET_* ↔ web data/assets.ts FLOW_CODE_ASSET_*。
--   节点从简=单节点行政 (业务惯例非技术约束 —— jc-oa 钩子走 server 内部 mapper 不过权限点,
--   oa-src「最后节点须行政」的技术约束消解, 见 docs/归档/任务计划-2026-10.md 批次 8 裁决)。
--   表单带「申请人」字段 = 代提载体 (裁决①: 维修记录不开放手工登记, 手工需求行政代填发起)。

-- ---------- ① 领用单 (钩子 assetIssueHook: 批完落 kind=领用, 申请人=领用人, note=用途+单号) ----------
INSERT INTO flow_form (code, name, description, fields, status, cat)
SELECT 'FM-ASSET-ISSUE', '资产领用申请',
       '固定资产领用。批完由系统自动落一条领用流转（台账「流转记录」可见）—— 表单申请人即领用人，本人不便时可由行政代提',
       '[{"key":"asset","label":"资产","type":"资产","req":true},{"key":"applicant","label":"申请人","type":"文本","req":true},{"key":"use","label":"用途","type":"文本","req":false}]',
       0, '固定资产'
WHERE NOT EXISTS (SELECT 1 FROM flow_form WHERE code = 'FM-ASSET-ISSUE');

INSERT INTO flow_def (form_id, version, nodes, hooks)
SELECT id, 1,
       '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内"}]',
       '[{"event":"approved","bean":"assetIssueHook"}]'
FROM flow_form WHERE code = 'FM-ASSET-ISSUE'
  AND NOT EXISTS (SELECT 1 FROM flow_def d JOIN flow_form f ON f.id = d.form_id
                  WHERE f.code = 'FM-ASSET-ISSUE' AND d.version = 1);

-- ---------- ② 租借单 (钩子 assetLoanHook: 批完落 kind=领用 + due_on=表单归还日期 = 租借在外) ----------
INSERT INTO flow_form (code, name, description, fields, status, cat)
SELECT 'FM-ASSET-LOAN', '资产租借申请',
       '固定资产短期借用，归还日期必填（批完落预计归还日，台账可查「租借在外」与到期）。表单申请人即借用人，行政可代提',
       '[{"key":"asset","label":"资产","type":"资产","req":true},{"key":"applicant","label":"申请人","type":"文本","req":true},{"key":"dueOn","label":"预计归还日期","type":"日期","req":true}]',
       0, '固定资产'
WHERE NOT EXISTS (SELECT 1 FROM flow_form WHERE code = 'FM-ASSET-LOAN');

INSERT INTO flow_def (form_id, version, nodes, hooks)
SELECT id, 1,
       '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内"}]',
       '[{"event":"approved","bean":"assetLoanHook"}]'
FROM flow_form WHERE code = 'FM-ASSET-LOAN'
  AND NOT EXISTS (SELECT 1 FROM flow_def d JOIN flow_form f ON f.id = d.form_id
                  WHERE f.code = 'FM-ASSET-LOAN' AND d.version = 1);

-- ---------- ③ 维修单 (钩子 assetRepairHook: 两写 = 送修流转 + 维修记录一行; 维修记录唯一写入口裁决①) ----------
INSERT INTO flow_form (code, name, description, fields, status, cat)
SELECT 'FM-ASSET-REPAIR', '设备维修申请',
       '设备送修申请。批完由系统自动落一条送修流转并记入台账「维修记录」（不开放手工登记，手工需求走本单代提）',
       '[{"key":"asset","label":"资产","type":"资产","req":true},{"key":"applicant","label":"申请人","type":"文本","req":true},{"key":"fault","label":"故障描述","type":"多行","req":true},{"key":"sentOn","label":"送修日期","type":"日期","req":true},{"key":"vendor","label":"维修商","type":"文本","req":false},{"key":"fee","label":"费用预估（元）","type":"金额","req":false}]',
       0, '固定资产'
WHERE NOT EXISTS (SELECT 1 FROM flow_form WHERE code = 'FM-ASSET-REPAIR');

INSERT INTO flow_def (form_id, version, nodes, hooks)
SELECT id, 1,
       '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内"}]',
       '[{"event":"approved","bean":"assetRepairHook"}]'
FROM flow_form WHERE code = 'FM-ASSET-REPAIR'
  AND NOT EXISTS (SELECT 1 FROM flow_def d JOIN flow_form f ON f.id = d.form_id
                  WHERE f.code = 'FM-ASSET-REPAIR' AND d.version = 1);

-- ---------- ④ 报废单 (钩子 assetScrapHook: 批完落 kind=报废, note=报废原因) ----------
INSERT INTO flow_form (code, name, description, fields, status, cat)
SELECT 'FM-ASSET-SCRAP', '资产报废申请',
       '固定资产报废。批完由系统自动落一条报废流转（资产转「已报废」，终态不可逆 —— 只能盘点）；表单申请人栏供行政代提',
       '[{"key":"asset","label":"资产","type":"资产","req":true},{"key":"applicant","label":"申请人","type":"文本","req":true},{"key":"reason","label":"报废原因","type":"多行","req":true},{"key":"scrapOn","label":"报废日期","type":"日期","req":true}]',
       0, '固定资产'
WHERE NOT EXISTS (SELECT 1 FROM flow_form WHERE code = 'FM-ASSET-SCRAP');

INSERT INTO flow_def (form_id, version, nodes, hooks)
SELECT id, 1,
       '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内"}]',
       '[{"event":"approved","bean":"assetScrapHook"}]'
FROM flow_form WHERE code = 'FM-ASSET-SCRAP'
  AND NOT EXISTS (SELECT 1 FROM flow_def d JOIN flow_form f ON f.id = d.form_id
                  WHERE f.code = 'FM-ASSET-SCRAP' AND d.version = 1);

COMMENT ON COLUMN flow_form.cat IS '表单业务分类 (V50 AB1): 新建必选, 值域常量单源 (前端 FORM_CATS + server 值域校验); 存量 NULL, 读侧归「其他」; 资产四单 V52 seed 落「固定资产」';

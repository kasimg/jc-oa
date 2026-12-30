-- V71 (固定资产刀2, 2026-10-20): 归还流 FM-ASSET-RETURN —— 唯一新流程 (申领/租借/维修/报废四单不动)。
--   照 V55 形状: flow_form + flow_def v1 单节点行政审核, def.hooks 预配 approved bean;
--   幂等只增: 按 code / (form_id,version) NOT EXISTS 判, 重放零行不重复。
--   批完由 assetReturnHook 落 kind=归还 流转 (守卫=在用可还, 含租借在外 —— 租借在外是「在用+带
--   due_on」的读侧现算态, 状态本身仍在用, AssetKindEnum.RETURN.allowedFrom 天然覆盖, 不改枚举);
--   通过后资产回「闲置」。表单字段 asset(req) + note(说明, 选填) —— 无申请人字段 (V57 同款,
--   申请人恒=发起会话人); code 常量双端注释互指: server FlowConstants.FORM_ASSET_RETURN ↔
--   web data/assets.ts FLOW_CODE_ASSET_RETURN (web 侧对称归刀3)。

INSERT INTO flow_form (code, name, description, fields, status, cat)
SELECT 'FM-ASSET-RETURN', '资产归还申请',
       '固定资产归还。批完由系统自动落一条归还流转（资产回「闲置」，租借在外的预计归还日一并清掉）—— 表单说明可留空，归还原因行政审核时可见',
       '[{"key":"asset","label":"资产","type":"资产","req":true},{"key":"note","label":"说明","type":"文本","req":false}]',
       0, '固定资产'
WHERE NOT EXISTS (SELECT 1 FROM flow_form WHERE code = 'FM-ASSET-RETURN');

INSERT INTO flow_def (form_id, version, nodes, hooks)
SELECT id, 1,
       '[{"n":"行政审核","who":{"kind":"role","val":"hr"},"mode":"single","act":"通过 / 驳回","notify":"站内"}]',
       '[{"event":"approved","bean":"assetReturnHook"}]'
FROM flow_form WHERE code = 'FM-ASSET-RETURN'
  AND NOT EXISTS (SELECT 1 FROM flow_def d JOIN flow_form f ON f.id = d.form_id
                  WHERE f.code = 'FM-ASSET-RETURN' AND d.version = 1);

-- V57 (批次8 F5, D5 用户裁决 2026-10-17: 完全取消代提): 资产四单 flow_form.fields 删 applicant
--   (申请人) 字段 —— 申请人恒 = 发起会话人 (flow_instance.initiated_by / initiator_name, 发起时
--   快照), 落账 who 由骨架 AssetFlowHook 统一改读发起人名, 四钩子不再读表单 applicant。存量在途
--   单实例 data 里残留的 applicant 键钩子不读 = 落账同样走发起人语义 (读侧自然达成, 实例 data
--   不清洗); 发起闸维持通用 flow.apply 不加资产域点 (口径钉: 契约 flow.md §2-D / asset.md §8)。
--   description 同批翻案: V55 四张单文案里的「代提」话术与裁决相抵, 与 web flows.seed.ts 同文刷。
--   只追加不 DOWN; 幂等: fields 按 @> 含 applicant 判, description 按 code 全量覆盖, 重放零改动。

-- ---------- ① fields 删 applicant 项 (jsonb 数组按键过滤重聚合, 四单一条 UPDATE) ----------
UPDATE flow_form SET fields = (
         SELECT COALESCE(jsonb_agg(e), '[]'::jsonb)
         FROM jsonb_array_elements(fields) e
         WHERE e->>'key' <> 'applicant')
WHERE code IN ('FM-ASSET-ISSUE', 'FM-ASSET-LOAN', 'FM-ASSET-REPAIR', 'FM-ASSET-SCRAP')
  AND fields @> '[{"key":"applicant"}]'::jsonb;

-- ---------- ② description 翻案 (「代提」话术下线, 申请人=发起人) ----------
UPDATE flow_form SET description =
       '固定资产领用。批完由系统自动落一条领用流转（台账「流转记录」可见）—— 申请人=发起人本人'
WHERE code = 'FM-ASSET-ISSUE';

UPDATE flow_form SET description =
       '固定资产短期借用，归还日期必填（批完落预计归还日，台账可查「租借在外」与到期）。申请人=发起人本人'
WHERE code = 'FM-ASSET-LOAN';

UPDATE flow_form SET description =
       '设备送修申请。批完由系统自动落一条送修流转并记入台账「维修记录」（不开放手工登记，维修一律走本单申请）'
WHERE code = 'FM-ASSET-REPAIR';

UPDATE flow_form SET description =
       '固定资产报废。批完由系统自动落一条报废流转（资产转「已报废」，终态不可逆 —— 只能盘点）'
WHERE code = 'FM-ASSET-SCRAP';

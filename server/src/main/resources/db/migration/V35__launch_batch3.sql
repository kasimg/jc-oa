-- =====================================================================
-- V35__launch_batch3.sql — mock 清零批 schema 批 3 (Schema批准 2026-10-03批3)
--
-- 本文件是队列 L18 一行落的**单个** migration (协议 docs/launch/PROMPT.md【第 3 步 施工】),
-- 落点仓「后」: 只落 DDL + 参考种子, 不建端点、不加 bootstrap 读键 (接真归 L19/L20/L21)。
-- 批 3 批准三项, 前两项是本文件的 DDL, 不得夹带; 第三项 (供应商 self 行级白名单) 非 DDL,
-- 归 L22 的 ScopeRules/谓词, 不在本 migration 里:
--   ① [批3·1] 会计科目两表 acct_subject + acct_map (L18 建表; L19 接真只读端点)
--   ② [批3·2] asset_item 补列 + asset_log 约束补强 (L18 落 DDL; L20/L21 接真)
--
-- ⚠ 追加段落后果 (与 V34 同款): dev 库落过 V35 后 flyway_schema_history 里那行 checksum 固定,
--   之后 append 新段会「文件 checksum ≠ 库里记录」→ 8083 首启拒启。办法:
--     delete from flyway_schema_history where version = '35';
--   再重启 8083 让整文件重放 —— 因此**本文件每一段都必须写成幂等**。
--
-- 参考种子与 exp_node (V18) 同构: 支出分类树参考数据一直落在 migration 里 (reset-dev 不重放
--   exp_node, 见 db/seed/reim.sql 头注), 会计科目/映射与固定资产台账种子照此落 V35, 使
--   (a) 8083 重启 Flyway 即「落表 + 灌种」一步到位、JDBC 抽查行数直接命中 (acct_subject=63 /
--       acct_map=26 / asset_item=5 / asset_log=6), (b) OaIntegrationTest 的 Flyway-only 临时库
--       同时有 exp_node 与 acct_map, 双向一致断言可比对两张活表。
--   leaf 不落列: 明细判定运行时按编码树推导 (照原站 AcctPolicy.deriveLeaf), 见 L19.
-- =====================================================================

-- ---------- 段① [批3·1] 会计科目两表 (L18 建表 / L19 接真) ----------
-- acct_subject: 会计科目表; cat=资产/负债/权益/成本/损益; dir=借/贷; aux 辅助核算维度 '/' 连接;
--   只读域, 无写端点 (做账功能本期不做, 见 PROMPT「已裁决不做」), 审计列照 BaseEntity 备将来实体扩展。
CREATE TABLE IF NOT EXISTS acct_subject (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(32)   NOT NULL,   -- 科目编码, 明细/汇总由编码树推导 (leaf 不落列)
    name        VARCHAR(100)  NOT NULL,
    cat         VARCHAR(16)   NOT NULL,   -- 资产 / 负债 / 权益 / 成本 / 损益
    dir         VARCHAR(8)    NOT NULL,   -- 借 / 贷
    aux         VARCHAR(200),             -- 辅助核算维度, '/' 连接 (账户/客户/项目/供应商/部门/员工); NULL=无
    note        VARCHAR(1000),            -- 备注; NULL=无
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_acct_subject_code UNIQUE (code)
);
COMMENT ON TABLE acct_subject IS '会计科目表 (V35 批3·1, L18): 只读 63 条, leaf 运行时按编码树推导, 不落列';

-- acct_map: 支出细目 → 借贷科目映射; node = 支出分类编码 (与 exp_node.code 同源);
--   credit 空 = 汇总节点 (实际分录按子细目走); warn 高危标注未落列 (批3·1 核准列仅 node/debit/credit/note),
--   E5-1 的 ⚠ 提示暂留前端 mock, 如需真轨回显另起行/等拍板, 本行不越列清单。
CREATE TABLE IF NOT EXISTS acct_map (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    node        VARCHAR(32)   NOT NULL,   -- 支出细目编码 E1/E1-1/.../E9, 与 exp_node.code 同源
    debit       VARCHAR(32)   NOT NULL,   -- 借方科目编码
    credit      VARCHAR(32),              -- 贷方科目编码; NULL=汇总节点 (无直接贷方)
    note        VARCHAR(1000),
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_acct_map_node UNIQUE (node)
);
COMMENT ON TABLE acct_map IS '支出细目→科目映射 (V35 批3·1, L18): 只读 26 条, 与 exp_node 26 细目双向一致';

-- 63 条科目: 逐字自前端 src/data/acct.ts ACCT_SUBJECTS 迁 (aux 数组 '/' 连接, 空→NULL; note 空→NULL)。
-- 幂等: ON CONFLICT (code) DO NOTHING —— 整文件重放不产生重行。
INSERT INTO acct_subject (code, name, cat, dir, aux, note) VALUES
    ('1001', '库存现金', '资产', '借', NULL, NULL),
    ('1002', '银行存款', '资产', '借', '账户', '明细按公司账户展开，取 coAccounts'),
    ('1122', '应收账款', '资产', '借', '客户/项目', NULL),
    ('1123', '预付账款', '资产', '借', '供应商', NULL),
    ('1331', '合同资产', '资产', '借', '客户/项目', '已按履约进度确认收入、但还没取得无条件收款权的部分。与应收账款必须分开 —— 混在一起会让应收账款既不是账龄口径也不是收款口径'),
    ('1221', '其他应收款', '资产', '借', '员工', NULL),
    ('1221.99', '其他应收款-待查', '资产', '借', NULL, '流水反查落空的临时挂账，限时清理'),
    ('1601', '固定资产', '资产', '借', '部门/项目', NULL),
    ('1602', '累计折旧', '资产', '贷', NULL, '资产类备抵科目，贷方增加'),
    ('1606', '固定资产清理', '资产', '借', NULL, NULL),
    ('2202', '应付账款', '负债', '贷', '供应商/项目', NULL),
    ('2203', '合同负债', '负债', '贷', '客户', '新收入准则口径，取代原「预收账款」：已收客户款但还没履约的部分'),
    ('2211', '应付职工薪酬', '负债', '贷', NULL, NULL),
    ('2211.01', '应付职工薪酬-工资', '负债', '贷', NULL, NULL),
    ('2211.02', '应付职工薪酬-社保', '负债', '贷', NULL, NULL),
    ('2211.03', '应付职工薪酬-公积金', '负债', '贷', NULL, NULL),
    ('2221', '应交税费', '负债', '贷', NULL, NULL),
    ('2221.01', '应交增值税-销项税额', '负债', '贷', NULL, NULL),
    ('2221.09', '应交税费-待转销项税额', '负债', '贷', NULL, '收入确认时点 ≠ 纳税义务发生时点。按履约进度确认收入时税额先挂这里，开票或收款时才转入销项税额。这是价税处理最容易做错的一处'),
    ('2221.02', '应交增值税-进项税额', '负债', '借', NULL, '进项在借方，是应交增值税的抵减'),
    ('2221.03', '应交税费-应交个人所得税', '负债', '贷', NULL, NULL),
    ('2221.04', '应交税费-应交城市维护建设税', '负债', '贷', NULL, NULL),
    ('2221.05', '应交税费-应交教育费附加', '负债', '贷', NULL, NULL),
    ('2221.06', '应交税费-应交企业所得税', '负债', '贷', NULL, NULL),
    ('2241', '其他应付款', '负债', '贷', '员工/供应商', NULL),
    ('2241.01', '其他应付款-员工报销', '负债', '贷', '员工', NULL),
    ('2241.02', '其他应付款-社保个人部分', '负债', '贷', NULL, NULL),
    ('2001', '短期借款', '负债', '贷', NULL, NULL),
    ('4001', '实收资本', '权益', '贷', NULL, NULL),
    ('4103', '本年利润', '权益', '贷', NULL, NULL),
    ('4104', '利润分配-未分配利润', '权益', '贷', NULL, NULL),
    ('5001', '生产成本', '成本', '借', '项目/部门', NULL),
    ('5001.01', '生产成本-人工成本', '成本', '借', '项目/部门', NULL),
    ('5001.02', '生产成本-项目成本', '成本', '借', '项目/供应商', NULL),
    ('5001.03', '生产成本-制造费用', '成本', '借', '部门', NULL),
    ('5001.04', '生产成本-折旧', '成本', '借', '部门/项目', NULL),
    ('5001.09', '生产成本-待分摊人工', '成本', '借', '部门', '没有分摊基数时的去处。硬分摊出来的数看着完整、实际是编的；挂在这里财务一眼看得见有多少人工没分下去'),
    ('5401', '主营业务成本', '成本', '借', '项目/供应商', NULL),
    ('5401.01', '主营业务成本-标注服务费', '成本', '借', '项目/供应商', NULL),
    ('5401.02', '主营业务成本-技术服务费', '成本', '借', '项目/供应商', NULL),
    ('5401.03', '主营业务成本-采集服务费', '成本', '借', '项目/供应商', NULL),
    ('5401.04', '主营业务成本-外协采购', '成本', '借', '项目/供应商', NULL),
    ('6001', '主营业务收入', '损益', '贷', '客户/项目', NULL),
    ('6051', '其他业务收入', '损益', '贷', NULL, NULL),
    ('6403', '税金及附加', '损益', '借', NULL, NULL),
    ('6601', '销售费用', '损益', '借', '部门', NULL),
    ('6601.01', '销售费用-职工薪酬', '损益', '借', '部门', NULL),
    ('6601.99', '销售费用-其他', '损益', '借', '部门', NULL),
    ('6602', '管理费用', '损益', '借', '部门', NULL),
    ('6602.01', '管理费用-房租', '损益', '借', '部门', NULL),
    ('6602.02', '管理费用-水电', '损益', '借', '部门', NULL),
    ('6602.03', '管理费用-物业', '损益', '借', '部门', NULL),
    ('6602.04', '管理费用-办公费', '损益', '借', '部门', NULL),
    ('6602.05', '管理费用-差旅费', '损益', '借', '部门/员工', NULL),
    ('6602.06', '管理费用-业务招待费', '损益', '借', '部门', NULL),
    ('6602.07', '管理费用-折旧', '损益', '借', '部门', NULL),
    ('6602.08', '管理费用-职工薪酬', '损益', '借', '部门', NULL),
    ('6602.99', '管理费用-其他', '损益', '借', '部门', NULL),
    ('6603', '财务费用', '损益', '借', NULL, NULL),
    ('6603.01', '财务费用-手续费', '损益', '借', NULL, NULL),
    ('6603.02', '财务费用-利息支出', '损益', '借', NULL, NULL),
    ('6711', '营业外支出', '损益', '借', NULL, NULL),
    ('6801', '所得税费用', '损益', '借', NULL, NULL)
ON CONFLICT (code) DO NOTHING;

-- 26 条映射: 逐字自前端 src/data/acct.ts ACCT_EXP_MAPS 迁 (credit/note 空→NULL; E5-1 warn 见上注未落列)。
-- node 编码集合 == exp_node.code 26 集合 (见 AcctSchemaBatch3Test 双向一致断言)。
INSERT INTO acct_map (node, debit, credit, note) VALUES
    ('E1', '5001.01', NULL, '人工成本汇总节点，实际按子细目走'),
    ('E1-1', '5001.01', '2211.01', '计提工资'),
    ('E1-2', '5001.01', '2211.02', '公司承担社保'),
    ('E1-3', '5001.01', '2211.03', '公司承担公积金'),
    ('E2', '5401', NULL, '项目成本汇总节点'),
    ('E2-1', '5401.01', '2202', '标注服务费 → 应付供应商'),
    ('E2-2', '5401.02', '2202', NULL),
    ('E2-3', '5401.03', '2202', NULL),
    ('E2-4', '5401.04', '2202', NULL),
    ('E3', '6602', NULL, '管理成本汇总节点'),
    ('E3-1', '6602.01', '2241.01', NULL),
    ('E3-2', '6602.02', '2241.01', NULL),
    ('E3-2-1', '6602.02', '2241.01', '电费'),
    ('E3-2-2', '6602.02', '2241.01', '水费'),
    ('E3-3', '6602.03', '2241.01', NULL),
    ('E3-4', '6602.04', '2241.01', NULL),
    ('E3-5', '6602.05', '2241.01', '差旅费，辅助核算带员工'),
    ('E3-6', '6602.06', '2241.01', NULL),
    ('E4', '6603', NULL, '财务成本汇总节点'),
    ('E4-1', '6603.01', '1002', '银行手续费，一般直接从账户扣'),
    ('E4-2', '6603.02', '1002', NULL),
    ('E5', '6403', NULL, '税费成本汇总节点'),
    ('E5-1', '2221.01', '1002', NULL),
    ('E5-2', '6403', '2221.04', '附加税（城建税+教育费附加）'),
    ('E5-3', '6801', '2221.06', '企业所得税'),
    ('E9', '6602.99', '2241.01', '兜底：其他 → 管理费用-其他')
ON CONFLICT (node) DO NOTHING;

-- ---------- 段② [批3·2] 固定资产补列 + 约束补强 (L18 落 DDL / L20-L21 接真) ----------
-- asset_item 补列: 按前端 AssetItem 逐列对照, V23 建表缺者补齐 (照「补列」方向, 不改既有列)。
--   V23 已有 code/name/cat/model/sn/buy_on/price/warranty_to/place/note + 审计列;
--   补 org/dept/project/depreciate/use_months/residual_rate/dep_from/audited/audit_at/audit_by/record_by。
--   dep_from/residual_rate/audit_at 用 VARCHAR 原样存 (前端 depFrom 混 'YYYY-MM' 与全日期、
--   residual_rate 混 '5'/'10'、audit_at 是 'YYYY-MM-DD HH:mm:ss' 或 '' —— 照抄不修正);
--   record_by 存建档人显示名 (created_by 是 BIGINT userId, 与前端 name 串不同源, L20 接真时再定)。
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS org          VARCHAR(32);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS dept         VARCHAR(100);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS project      VARCHAR(64);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS depreciate   BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS use_months   INT;
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS residual_rate VARCHAR(16);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS dep_from     VARCHAR(16);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS audited      BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS audit_at     VARCHAR(32);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS audit_by     VARCHAR(100);
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS record_by    VARCHAR(100);
COMMENT ON COLUMN asset_item.use_months IS '使用年限(月) (V35 批3·2, L18; 折旧直线法现算入参)';
COMMENT ON COLUMN asset_item.audited IS '是否已审核 (V35 批3·2, L18; 已审核档不可删, 需先反审核)';

-- asset_log 约束补强: kind 值域照 V23 注释 (1 领用 2 归还 3 调拨 4 送修 5 修复 6 报废 7 丢失 8 盘点),
--   V23 只有列注释、无 CHECK; 补一条 CHECK 拦住脏值 (幂等: drop then add)。
ALTER TABLE asset_log DROP CONSTRAINT IF EXISTS ck_asset_log_kind;
ALTER TABLE asset_log ADD CONSTRAINT ck_asset_log_kind CHECK (kind BETWEEN 1 AND 8);
COMMENT ON CONSTRAINT ck_asset_log_kind ON asset_log IS '流转类型值域 (V35 批3·2, L18): 1~8 照 V23 注释';

-- 5 条台账: 逐字自前端 src/data/assets.ts ASSET_ITEMS 迁 (id→code, ''→NULL, at→created_at)。
-- cat 混存编码与中文名、dep_from 混 'YYYY-MM' 与全日期、编号三格式并存 —— 照抄不修正 (原站脏数据语义)。
INSERT INTO asset_item (code, name, cat, model, sn, buy_on, price, warranty_to, place, note,
                        org, dept, project, depreciate, use_months, residual_rate, dep_from,
                        audited, audit_at, audit_by, record_by, created_at)
VALUES
    ('ZC-2026-001', '联想ThinkPad X1 笔记本', '01', NULL, 'ThinkPad X1 Carbon', DATE '2026-08-15', 1000, DATE '2029-08-15', 'PF-3XK7T2', NULL,
     NULL, NULL, NULL, TRUE, 36, '5', '2026-07', TRUE, '2026-09-23 01:56:04', '管理员', '孙黎', TIMESTAMPTZ '2026-09-16 21:40:23'),
    ('ZC-2026-002', '戴尔标注工作站', '标注工位设备', 'OptiPlex 7010', NULL, DATE '2026-08-20', 0, NULL, NULL, NULL,
     NULL, '项目部', NULL, TRUE, 48, '5', '2026-09', FALSE, NULL, NULL, '孙黎', TIMESTAMPTZ '2026-09-16 21:45:46'),
    ('AS0001', '荣耀笔记本电脑', '笔记本电脑', '35435435435', NULL, DATE '2026-09-22', 5888, NULL, '5楼库房', NULL,
     NULL, '镇江嘉创', NULL, TRUE, 48, '10', '2026-09-23', FALSE, NULL, NULL, '王建国', TIMESTAMPTZ '2026-09-22 15:01:52'),
    ('01-04-2026-00001', '戴尔标注工作站', '04', '123', NULL, DATE '2026-08-20', 12000, DATE '2027-09-22', NULL, NULL,
     '01', '项目部', NULL, TRUE, 48, '5', '2026-09', TRUE, '2026-09-23 01:56:04', '管理员', '管理员', TIMESTAMPTZ '2026-09-22 16:40:13'),
    ('01-01-2026-00001', '联想ThinkPad X1 笔记本', '01', NULL, 'ThinkPad X1 Carbon', DATE '2026-08-15', 1000, DATE '2029-08-15', 'PF-3XK7T2', NULL,
     '01', NULL, NULL, TRUE, 36, '5', '2026-07', TRUE, '2026-09-23 01:56:04', '管理员', '管理员', TIMESTAMPTZ '2026-09-23 01:56:04')
ON CONFLICT (code) DO NOTHING;

-- 6 条流转: 逐字自前端 src/data/assets.ts ASSET_LOGS 迁 (kind 文本→V23 码; who/note ''→NULL; at→created_at; by→operator_name)。
-- asset_log 无自然唯一键 (append-only), 幂等按 (asset_code, kind, operator_name) 三元组 NOT EXISTS 兜底。
INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'ZC-2026-001', 1, '陈珊', NULL, '孙黎', TIMESTAMPTZ '2026-09-16 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'ZC-2026-001' AND kind = 1 AND operator_name = '孙黎');

INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'ZC-2026-002', 1, '陈珊', NULL, '孙黎', TIMESTAMPTZ '2026-09-16 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'ZC-2026-002' AND kind = 1 AND operator_name = '孙黎');

INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'AS0001', 1, '赵立佳', '旧电脑太卡', '王建国', TIMESTAMPTZ '2026-09-24 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'AS0001' AND kind = 1 AND operator_name = '王建国');

INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'AS0001', 2, NULL, '不用了，不好用', '王建国', TIMESTAMPTZ '2026-09-28 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'AS0001' AND kind = 2 AND operator_name = '王建国');

INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'AS0001', 4, NULL, '键盘坏了', '王建国', TIMESTAMPTZ '2026-09-30 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'AS0001' AND kind = 4 AND operator_name = '王建国');

INSERT INTO asset_log (asset_code, kind, who, note, operator_name, created_at)
SELECT 'AS0001', 5, NULL, NULL, '王建国', TIMESTAMPTZ '2026-10-22 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM asset_log WHERE asset_code = 'AS0001' AND kind = 5 AND operator_name = '王建国');

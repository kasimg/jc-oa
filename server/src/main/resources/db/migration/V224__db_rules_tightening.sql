-- =====================================================================
-- V224__db_rules_tightening.sql — 数据库规则第二档收紧 (2026-11-07 拍板, 总板 267/272/273/282):
--   五段:
--   ① 存量预检 (照 V179 两段式): 逐闸查违规行, 收集到临时表, 有则 RAISE EXCEPTION 列明细。
--      不自愈 —— 越界格式没有唯一修复口径, 人工定夺后重跑。
--   ② exp_node 孤儿挂回: V18:35-55 同一条 INSERT 里子查询看不到本语句新插的 E3-2,
--      E3-2-1(电费)/E3-2-2(水费) 的 parent_id 落成 NULL (ExpNodeCodes javadoc 记账的历史坑),
--      库侧 uk_exp_node_sibling (V18:24) 按 COALESCE(parent_id,0),name 判组 —— 孤儿被当一级,
--      新增一级「电费」撞唯一冒 SYS-500 (ExpErrorCode 原无 DUP_UKS 映射)。按 code 修数据
--      (生产 id 可能不同, 不按 id), 只捞 parent_id IS NULL 的孤儿, 幂等。
--   ③ 对公账户唯一改 live 行: uk_co_account_no 原是全表 UNIQUE (V18:88), 软删行永久占号,
--      删后重录同号应用层放行、insert 撞唯一折 COA-0004, 列表里却看不到占号行。改部分唯一
--      索引 WHERE deleted = FALSE (V9 uk_sup_bank_account 先例); 现全表不重号, 无需洗数据。
--      服务层 catch (CoAcctWriteService.insertNew) 保留作并发兜底。
--   ④ 第二档四项 DB 闸 (服务端闸已背书, 下落库层防绕过应用的写库路径; 口径逐条镜像既有背书):
--      * ck_cus_contract_tax_rate   合同税率 0~100 (百分数存法, V21 DEFAULT 6; 服务端本刀同步补)
--      * ck_cus_customer_invoice_*  开票三项格式 (CUS-0012 CustomerConstants 同正则; 去空白再判,
--                                   空值放行 —— 库里存的带内部空格原文是合法形态, 不剥内部空格只
--                                   剥首尾外的全部空白以对齐应用层「归一化后判」口径)
--      * ck_daily_report_quality    日报合格率 0~100 或空 (PRJ-0035 同闸; quality 缺失/空串/
--                                   数字都放行; 先正则判数字再 cast, 非数字拒而不是 CHECK 抛错)
--      * uk_prj_project_customer_name  同客户下 live 项目名唯一 (服务端 PRJ-0022 整名相等同判据,
--                                   2026-11-07 拍板推翻 ProjectNameGuard 「不补唯一索引」旧决定)
--   ⑤ 空字典类型守卫删除: acceptance_stage / customer_industry / data_type / supplier_category /
--      tag_customer 五个 V2/V5/V8/V9/V10/V13 遗留类型全仓零消费 (在用的是驼峰 acceptStage/
--      industry/dataType/teamCat, seed system.sql 头注「划归各域自行处置」即本段)。
--      只删「名单内且没有任何字典项」的类型 —— 生产上万一有项 (含软删行) 自动保留。
-- =====================================================================

-- ---------- ① 存量预检 (与段②③④各闸逐条镜像; 违规即炸, 列前 20 条明细) ----------
-- 表名带版本: V179 的会话级 temp 表随连接回池不消亡, Flyway 同连接续跑本迁移时裸名会撞
CREATE TEMP TABLE _violations_v224 (gate TEXT, detail TEXT);

INSERT INTO _violations_v224
-- ③ live 行重号 (全表唯一约束在位时不可能出现, 防绕过约束的直写形态)
SELECT 'uk_co_account_no', 'acct_no=' || acct_no || ' 行数=' || count(*) FROM co_account WHERE deleted = FALSE GROUP BY acct_no HAVING count(*) > 1
-- ④a 合同税率越界
UNION ALL SELECT 'ck_cus_contract_tax_rate', 'id=' || id || ' tax_rate=' || tax_rate FROM cus_contract WHERE tax_rate IS NOT NULL AND (tax_rate < 0 OR tax_rate > 100)
-- ④b 开票三项格式 (去空白判; NULLIF 空放行)
UNION ALL SELECT 'ck_cus_customer_invoice_tax_no', 'id=' || id || ' tax_no=' || tax_no FROM cus_customer_invoice
    WHERE NULLIF(regexp_replace(tax_no, '\s', '', 'g'), '') IS NOT NULL
      AND regexp_replace(tax_no, '\s', '', 'g') !~ '^[0-9A-HJ-NPQRTUWXY]{18}$'
UNION ALL SELECT 'ck_cus_customer_invoice_phone', 'id=' || id || ' phone=' || phone FROM cus_customer_invoice
    WHERE NULLIF(regexp_replace(phone, '\s', '', 'g'), '') IS NOT NULL
      AND regexp_replace(phone, '\s', '', 'g') !~ '^[0-9+\-]{5,20}$'
UNION ALL SELECT 'ck_cus_customer_invoice_bank_acct', 'id=' || id || ' bank_account=' || bank_account FROM cus_customer_invoice
    WHERE NULLIF(regexp_replace(bank_account, '\s', '', 'g'), '') IS NOT NULL
      AND (regexp_replace(bank_account, '\s', '', 'g') !~ '^[0-9]+$'
           OR length(regexp_replace(bank_account, '\s', '', 'g')) NOT BETWEEN 9 AND 25)
-- ④c 日报合格率: 缺失/空串放行; 非数字垃圾与越界数都算违规 (CASE 保 cast 只在数字形态发生)
UNION ALL SELECT 'ck_daily_report_quality', 'id=' || id || ' quality=' || COALESCE(qty->>'quality', '(null)') FROM daily_report
    WHERE NULLIF(qty->>'quality', '') IS NOT NULL
      AND CASE WHEN qty->>'quality' ~ '^[0-9]+(\.[0-9]+)?$'
               THEN (qty->>'quality')::numeric NOT BETWEEN 0 AND 100
               ELSE TRUE END
-- ④d 同客户下 live 项目名重复
UNION ALL SELECT 'uk_prj_project_customer_name', 'customer_id=' || customer_id || ' name=' || name FROM prj_project WHERE deleted = FALSE GROUP BY customer_id, name HAVING count(*) > 1
-- ② 修复将撞: 孤儿挂回目标层已有同名行 (撞 uk_exp_node_sibling, 无自愈口径人工定夺)
UNION ALL SELECT 'exp_node_orphan_fix', 'code=' || c.code || ' 与 E3-2 下同名行并存' FROM exp_node c
    WHERE c.code IN ('E3-2-1', 'E3-2-2') AND c.parent_id IS NULL
      AND EXISTS (SELECT 1 FROM exp_node p
                   WHERE p.code = 'E3-2'
                     AND EXISTS (SELECT 1 FROM exp_node s
                                  WHERE s.parent_id = p.id AND s.name = c.name AND s.id <> c.id));

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM _violations_v224) THEN
        RAISE EXCEPTION 'V224 存量预检: % 行违规, 无自愈口径须人工定夺后重跑。明细(最多20条): %',
            (SELECT count(*) FROM _violations_v224),
            (SELECT string_agg(gate || ' → ' || detail, ' ; ') FROM
                (SELECT gate, detail FROM _violations_v224 ORDER BY gate, detail LIMIT 20) t);
    END IF;
END $$;

-- ---------- ② exp_node 孤儿挂回 (按 code 修; 子查询取不到 E3-2 时 UPDATE 空转不误伤) ----------
UPDATE exp_node child
   SET parent_id = (SELECT p.id FROM exp_node p WHERE p.code = 'E3-2')
 WHERE child.code IN ('E3-2-1', 'E3-2-2')
   AND child.parent_id IS NULL;

-- ---------- ③ 对公账户唯一改 live 行 (删全表约束建部分唯一索引, 索引沿用原约束名) ----------
ALTER TABLE co_account DROP CONSTRAINT uk_co_account_no;
CREATE UNIQUE INDEX uk_co_account_no ON co_account (acct_no) WHERE deleted = FALSE;
COMMENT ON INDEX uk_co_account_no IS
    '对公账户账号唯一只算 live 行 (2026-11-07 拍板; 软删行不占号, 删后重录同号放行; V9 uk_sup_bank_account 先例; 服务层 catch 作并发兜底)';

-- ---------- ④ 第二档四项 DB 闸 ----------
ALTER TABLE cus_contract ADD CONSTRAINT ck_cus_contract_tax_rate
    CHECK (tax_rate IS NULL OR tax_rate BETWEEN 0 AND 100);
COMMENT ON CONSTRAINT ck_cus_contract_tax_rate ON cus_contract IS
    '合同税率百分数存法 0~100 (2026-11-07 第二档; 服务端 CUS-0013 同闸; 财务 0~1 小数存法另案统一)';

ALTER TABLE cus_customer_invoice ADD CONSTRAINT ck_cus_customer_invoice_tax_no
    CHECK (NULLIF(regexp_replace(tax_no, '\s', '', 'g'), '') IS NULL
           OR regexp_replace(tax_no, '\s', '', 'g') ~ '^[0-9A-HJ-NPQRTUWXY]{18}$');
ALTER TABLE cus_customer_invoice ADD CONSTRAINT ck_cus_customer_invoice_phone
    CHECK (NULLIF(regexp_replace(phone, '\s', '', 'g'), '') IS NULL
           OR regexp_replace(phone, '\s', '', 'g') ~ '^[0-9+\-]{5,20}$');
ALTER TABLE cus_customer_invoice ADD CONSTRAINT ck_cus_customer_invoice_bank_acct
    CHECK (NULLIF(regexp_replace(bank_account, '\s', '', 'g'), '') IS NULL
           OR (regexp_replace(bank_account, '\s', '', 'g') ~ '^[0-9]+$'
               AND length(regexp_replace(bank_account, '\s', '', 'g')) BETWEEN 9 AND 25));
COMMENT ON CONSTRAINT ck_cus_customer_invoice_tax_no ON cus_customer_invoice IS
    '开票税号 USCC 18 位字符集, 去空白后判 (2026-11-07 第二档; 服务端 CUS-0012 同闸, 空值放行)';
COMMENT ON CONSTRAINT ck_cus_customer_invoice_phone ON cus_customer_invoice IS
    '开票电话去空白后 5~20 位数字/横线/加号 (2026-11-07 第二档; 服务端 CUS-0012 同闸, 空值放行)';
COMMENT ON CONSTRAINT ck_cus_customer_invoice_bank_acct ON cus_customer_invoice IS
    '开票对公账号去空白后 9~25 位数字 (2026-11-07 第二档; 服务端 CUS-0012 同闸, 空值放行)';

ALTER TABLE daily_report ADD CONSTRAINT ck_daily_report_quality
    CHECK (NULLIF(qty->>'quality', '') IS NULL
           OR CASE WHEN qty->>'quality' ~ '^[0-9]+(\.[0-9]+)?$'
                   THEN (qty->>'quality')::numeric BETWEEN 0 AND 100
                   ELSE FALSE END);
COMMENT ON CONSTRAINT ck_daily_report_quality ON daily_report IS
    '日报合格率 0~100 或空, 先正则判数字再 cast (2026-11-07 第二档; 服务端 PRJ-0035 同闸; 非数字拒而非 CHECK 抛错)';

CREATE UNIQUE INDEX uk_prj_project_customer_name ON prj_project (customer_id, name) WHERE deleted = FALSE;
COMMENT ON INDEX uk_prj_project_customer_name IS
    '同客户下 live 项目名唯一 (2026-11-07 拍板推翻「不补唯一索引」旧决定: 服务端 PRJ-0022 已当硬规则拦, 库层跟上一致)';

-- ---------- ⑤ 空字典类型守卫删除 (名单内且没有任何字典项才删, 有项含软删行自动保留) ----------
DELETE FROM sys_dict_type t
 WHERE t.dict_type IN ('acceptance_stage', 'customer_industry', 'data_type',
                       'supplier_category', 'tag_customer')
   AND NOT EXISTS (SELECT 1 FROM sys_dict_data d WHERE d.dict_type = t.dict_type);

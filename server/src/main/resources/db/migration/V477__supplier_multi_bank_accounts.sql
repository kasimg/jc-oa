-- =====================================================================
-- V477__supplier_multi_bank_accounts.sql — 供应商多收款账户一对多落表与结算单四要素快照
--   1. 解除 sup_bank_account 单条约束 uk_sup_bank_account，新增 remark（备注/用途）列
--   2. 迁移存量 sys_field_data.extraAccounts 进 sup_bank_account，并移除 JSON 溢出键
--   3. 归整 is_default（同供应商有生效行时有且仅有一条默认），建同供应商账号唯一与默认唯一索引
--   4. settle_bill 补 account_holder_snapshot / branch_no_snapshot 列并按账号回填历史行
-- =====================================================================

DROP INDEX IF EXISTS uk_sup_bank_account;

ALTER TABLE sup_bank_account
    ADD COLUMN IF NOT EXISTS remark VARCHAR(200);

COMMENT ON TABLE sup_bank_account IS '供应商收款账户 (一对多，每家 1~20 个，恒有且仅有一个默认账户；账号脱敏/明文口径随密文基建统一)';
COMMENT ON COLUMN sup_bank_account.remark IS '备注/用途 (选填，如基本户、专户)';

-- 迁移 sys_field_data.extraAccounts (biz_object='supplier') 至 sup_bank_account
-- 同供应商内按去空白账号去重，并跳过已存在于 sup_bank_account 的账号
WITH raw_extras AS (
    SELECT
        e.biz_id AS supplier_id,
        trim(coalesce(item->>'bank', '')) AS bank_name,
        trim(coalesce(item->>'bankNo', '')) AS branch_no,
        trim(coalesce(item->>'acct', '')) AS account_no_enc,
        trim(coalesce(item->>'holder', '')) AS account_name,
        coalesce((item->>'def')::boolean, FALSE) AS is_default,
        nullif(trim(coalesce(item->>'remark', '')), '') AS remark,
        ord
    FROM sys_field_data e
    CROSS JOIN LATERAL jsonb_array_elements(
        CASE
            WHEN jsonb_typeof(e.data->'extraAccounts') = 'array' THEN e.data->'extraAccounts'
            ELSE '[]'::jsonb
        END
    ) WITH ORDINALITY AS arr(item, ord)
    WHERE e.biz_object = 'supplier'
      AND e.deleted = FALSE
      AND trim(coalesce(item->>'acct', '')) <> ''
),
dedup_extras AS (
    SELECT DISTINCT ON (r.supplier_id, r.account_no_enc)
        r.supplier_id,
        r.bank_name,
        r.branch_no,
        r.account_no_enc,
        r.account_name,
        r.is_default,
        r.remark,
        r.ord
    FROM raw_extras r
    WHERE NOT EXISTS (
        SELECT 1
        FROM sup_bank_account b
        WHERE b.supplier_id = r.supplier_id
          AND b.account_no_enc = r.account_no_enc
          AND b.deleted = FALSE
    )
    ORDER BY r.supplier_id, r.account_no_enc, r.ord
)
INSERT INTO sup_bank_account (
    supplier_id, bank_name, branch_no, account_no_enc, account_name, is_default, remark, deleted
)
SELECT
    supplier_id, bank_name, branch_no, account_no_enc, account_name, FALSE, remark, FALSE
FROM dedup_extras
ORDER BY supplier_id, ord;

-- 清理扩展载体中的 extraAccounts 键（保留 tags 等其余键）
UPDATE sys_field_data
SET data = data - 'extraAccounts',
    updated_at = now()
WHERE biz_object = 'supplier'
  AND data ? 'extraAccounts';

-- 归整默认账户：若同供应商有多条 default=true，仅保留 id 最小的一条
WITH ranked_defaults AS (
    SELECT
        id,
        ROW_NUMBER() OVER (PARTITION BY supplier_id ORDER BY id ASC) AS rn
    FROM sup_bank_account
    WHERE deleted = FALSE AND is_default = TRUE
)
UPDATE sup_bank_account b
SET is_default = FALSE,
    updated_at = now()
FROM ranked_defaults r
WHERE b.id = r.id AND r.rn > 1;

-- 若同供应商有生效账户但没有默认账户，将 id 最小的一条置为默认
WITH missing_default_suppliers AS (
    SELECT
        supplier_id,
        MIN(id) AS first_id
    FROM sup_bank_account
    WHERE deleted = FALSE
    GROUP BY supplier_id
    HAVING BOOL_OR(is_default) = FALSE
)
UPDATE sup_bank_account b
SET is_default = TRUE,
    updated_at = now()
FROM missing_default_suppliers m
WHERE b.id = m.first_id;

-- 新部分唯一索引：同供应商内账号不可重复；同供应商至多 1 个默认账户
CREATE UNIQUE INDEX IF NOT EXISTS uk_sup_bank_account_no
    ON sup_bank_account (supplier_id, account_no_enc)
    WHERE deleted = FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS uk_sup_bank_account_default
    ON sup_bank_account (supplier_id)
    WHERE is_default = TRUE AND deleted = FALSE;

-- 结算单收款账户四要素完整快照（补齐开户名与银行行号）
ALTER TABLE settle_bill
    ADD COLUMN IF NOT EXISTS account_holder_snapshot VARCHAR(100);

ALTER TABLE settle_bill
    ADD COLUMN IF NOT EXISTS branch_no_snapshot VARCHAR(50);

COMMENT ON COLUMN settle_bill.account_holder_snapshot IS '开户名快照（发起成单时定格）';
COMMENT ON COLUMN settle_bill.branch_no_snapshot IS '银行行号快照（发起成单时定格）';

-- 回填历史结算单 account_id（原 extraAccounts 备用账户占 0 或悬空 id）
UPDATE settle_bill sb
SET account_id = ba.id
FROM sup_bank_account ba
WHERE sb.supplier_id = ba.supplier_id
  AND ba.deleted = FALSE
  AND sb.account_snapshot = ba.account_no_enc
  AND (
      sb.account_id IS NULL
      OR sb.account_id = 0
      OR NOT EXISTS (
          SELECT 1 FROM sup_bank_account x
          WHERE x.id = sb.account_id AND x.deleted = FALSE
      )
  );

-- 回填历史结算单的开户名与行号快照（优先按 account_id，再按 supplier_id + account_snapshot）
UPDATE settle_bill sb
SET account_holder_snapshot = COALESCE(sb.account_holder_snapshot, ba.account_name),
    branch_no_snapshot = COALESCE(sb.branch_no_snapshot, ba.branch_no)
FROM sup_bank_account ba
WHERE sb.account_id = ba.id
  AND ba.supplier_id = sb.supplier_id
  AND (sb.account_holder_snapshot IS NULL OR sb.branch_no_snapshot IS NULL);

UPDATE settle_bill sb
SET account_holder_snapshot = COALESCE(sb.account_holder_snapshot, ba.account_name),
    branch_no_snapshot = COALESCE(sb.branch_no_snapshot, ba.branch_no)
FROM sup_bank_account ba
WHERE sb.supplier_id = ba.supplier_id
  AND sb.account_snapshot = ba.account_no_enc
  AND ba.deleted = FALSE
  AND (sb.account_holder_snapshot IS NULL OR sb.branch_no_snapshot IS NULL);

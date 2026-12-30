-- =====================================================================
-- V34__launch_batch2.sql — 上线修复线批 2 (Schema批准 2026-10-02批2)
--
-- 本文件是 L11 / L12 / L13 三行**共用**的单个 migration (协议 docs/launch/PROMPT.md
-- 【第 3 步 施工】), 先开工的行建号、后两行只 append 自己的段落。批 2 批准范围四项,
-- 不得夹带:
--   ① sup_file 加 path 列                        (L11, 已落 段①)
--   ② settle_apply_line 加 coef + list_price     (L12, 待落)
--   ③ settle_bill 唯一索引改部分唯一              (L12, 待落)
--   ④ 银行流水无单据核销表态备注列 matchNote       (L13, 待落)
--
-- ⚠ 追加段落的后果 (下一行开工必读, 与 V33 同款): dev 库一旦落过 V34,
--   flyway_schema_history 里那行的 checksum 就固定了; 之后往本文件 append 新段会让
--   「文件 checksum ≠ 库里记录的 checksum」→ 8083 首启拒启。办法:
--     delete from flyway_schema_history where version = '34';
--   然后重启 8083 让整文件重放 —— 因此**本文件每一段都必须写成幂等**。
-- =====================================================================

-- ---------- 段① [批2·1] sup_file.path (L11) ----------
-- 供应商材料文件相对落盘路径 (/file/upload 返回的 <biz>/<yyyyMM>/<hash>_<名>, 域=supplier)。
-- NULL/空 = 历史行只有元数据、盘上无实体件 (与 settle stamp_files、flow _files 的升格口径同型)。
ALTER TABLE sup_file ADD COLUMN IF NOT EXISTS path VARCHAR(300);
COMMENT ON COLUMN sup_file.path IS '落盘相对路径 (V34 批2·1, L11); NULL=历史行无实体件';

-- ---------- 段② [批2·2] settle_apply_line 加 coef + list_price (L12) ----------
-- coef: 结算系数 %, 0~100, 缺省 100 = 全额 (前端 lineCoef 口径; 金额=ROUND(amount×coef/100)+bonus)。
-- list_price: 改前执行价快照 (SRC l.ap 语义, 一次写死、后续改价不追溯); NULL=无快照 (历史行)。
ALTER TABLE settle_apply_line ADD COLUMN IF NOT EXISTS coef INT NOT NULL DEFAULT 100;
ALTER TABLE settle_apply_line ADD COLUMN IF NOT EXISTS list_price NUMERIC(14,4);
COMMENT ON COLUMN settle_apply_line.coef IS '结算系数% 0~100 缺省100 (V34 批2·2, L12/F79)';
COMMENT ON COLUMN settle_apply_line.list_price IS '改前执行价快照 (V34 批2·2, L12/F81; NULL=无快照)';

-- ---------- 段③ [批2·3] settle_bill 唯一索引改部分唯一 (L12) ----------
-- 原约束 UNIQUE (supplier_id, payer_id, pay_month, is_supplement) 把补单也算在全表唯一里:
-- 同月补第二张 (is_supplement=true) 与第一张补单键完全相同 → 必撞。改部分唯一:
-- 只有首张 (is_supplement=false) 保 供应商×打款公司×付款月 唯一, 补单多张由应用层
-- 发号判重兜底 (bill-generate 的 -B / -B2 后缀参与判重, F78①); 已退回 (status=7) 豁免
-- —— 退回单不算在用键 (前端 supplement 判定 b.state!==已退回 同款), 释放后重新生成的
-- 首张不发新号也会撞库侧唯一, 故谓词排除。补单 (true) 不进本索引, 多张合法。
ALTER TABLE settle_bill DROP CONSTRAINT IF EXISTS uk_settle_bill;
CREATE UNIQUE INDEX IF NOT EXISTS uk_settle_bill_first ON settle_bill (supplier_id, payer_id, pay_month)
    WHERE is_supplement = FALSE AND status <> 7;
COMMENT ON INDEX uk_settle_bill_first IS '在用首张结算单唯一 (V34 批2·3, L12; 已退回豁免); 补单发号判重兜底';

-- =====================================================================
-- V179__business_invariant_gates.sql — 业务批值域硬闸下落 (2026-10-29 约束补齐刀·第一档):
--   早期业务批 (V8~V35) 的枚举/金额/百分比/日期不变量此前只有服务端闸
--   (CUS-0011 / STL-0023 / PRJ-0035 等), 绕过应用的写库路径 (seed / 导入 /
--   手工 SQL) 无闸。本迁移把「列注释或服务端闸已背书」的约 60 条不变量
--   下落为 DB 层 CHECK, 两段:
--   ① 存量预检: 逐闸查越界行, 收集到临时表, 有则 RAISE EXCEPTION 列明细。
--      不自愈 —— 枚举越界/负金额没有唯一修复口径, 人工定夺后重跑。
--   ② 建闸: 逐条 ADD CONSTRAINT (Flyway 每库单次执行, 不做判存幂等;
--      日后值域扩展走 V146 惯例 DROP→迁数据→ADD 更宽)。
--   口径全部取自既有背书, 不发明: 列注释 (coef 0~100 / batch mid·end /
--   revenue_share_pct %) / 服务端闸 (STL-0023 非负 / PRJ 闸) / 状态机注释。
--   不下落清单 (误伤防护):
--   * settle_*.bonus / settle_bill.bonus —— 奖+/罚- 有符号是设计 (V15:68)
--   * fin_invoice.amount_incl —— 红冲=负数 (V16:34 明示)
--   * fin_invoice.tax_rate —— 已有 CHECK (0≤rate<1), 口径分裂另案
--   * bank_flow.balance —— 透支可负; bank_flow.amount —— 导入解析无符号
--     保证, 口径存疑待查, 本刀不落
--   * rd_non_dev.state / short_loan.interest_rate —— flow 退役后无消费方 /
--     服务端零用法, 值域无背书不发明
--   * JSONB 内逐元素 (contract.terms.pct / daily_report.qty / exam.grades)
--     —— 第二档, 另案拍板
--   * 跨行断言 (STL-0024 至少一行>0) 与全部 FK —— PG CHECK 禁子查询 /
--     本仓零 FK 哲学 (V1)
-- =====================================================================

-- ---------- ① 存量预检 (与段②各闸逐条镜像; 越界即炸, 列前 20 条明细) ----------
-- temp 表用会话级而非 ON COMMIT DROP: Flyway 单事务执行两者等价,
-- 但 psql autocommit 直跑时后者建完即删 (2026-10-29 实测坑)。
CREATE TEMP TABLE _violations (gate TEXT, detail TEXT);

INSERT INTO _violations
SELECT 'ck_settle_apply_pay_way',      'id=' || id || ' pay_way=' || pay_way FROM settle_apply WHERE pay_way NOT IN (1,2,3)
UNION ALL SELECT 'ck_settle_apply_status',   'id=' || id || ' status=' || status FROM settle_apply WHERE status NOT BETWEEN 0 AND 6
UNION ALL SELECT 'ck_settle_apply_settled_at','id=' || id FROM settle_apply WHERE settled_at IS NOT NULL AND settled_at < created_at
UNION ALL SELECT 'ck_settle_apply_line_qty',  'id=' || id || ' qty=' || qty FROM settle_apply_line WHERE qty < 0
UNION ALL SELECT 'ck_settle_apply_line_price','id=' || id || ' price=' || price FROM settle_apply_line WHERE price IS NOT NULL AND price < 0
UNION ALL SELECT 'ck_settle_apply_line_amount','id=' || id || ' amount=' || amount FROM settle_apply_line WHERE amount < 0
UNION ALL SELECT 'ck_settle_apply_line_coef', 'id=' || id || ' coef=' || coef FROM settle_apply_line WHERE coef NOT BETWEEN 0 AND 100
UNION ALL SELECT 'ck_settle_apply_step_action','id=' || id || ' action=' || action FROM settle_apply_step WHERE action NOT BETWEEN 0 AND 6
UNION ALL SELECT 'ck_settle_bill_status',     'id=' || id || ' status=' || status FROM settle_bill WHERE status NOT BETWEEN 0 AND 7
UNION ALL SELECT 'ck_settle_bill_amount',     'id=' || id || ' amount=' || amount FROM settle_bill WHERE amount < 0
UNION ALL SELECT 'ck_fin_invoice_direction',  'id=' || id || ' direction=' || direction FROM fin_invoice WHERE direction NOT IN (1,2)
UNION ALL SELECT 'ck_fin_invoice_deduct_type','id=' || id || ' deduct_type=' || deduct_type FROM fin_invoice WHERE deduct_type NOT IN (1,2,3)
UNION ALL SELECT 'ck_fin_invoice_pay_state',  'id=' || id || ' pay_state=' || pay_state FROM fin_invoice WHERE pay_state NOT IN (0,1,2)
UNION ALL SELECT 'ck_fin_receivable_status',  'id=' || id || ' status=' || status FROM fin_receivable WHERE status NOT IN (0,1,2)
UNION ALL SELECT 'ck_fin_ar_dunning_method',  'id=' || id || ' method=' || method FROM fin_ar_dunning WHERE method NOT IN (1,2,3,4)
UNION ALL SELECT 'ck_reim_fee_type',          'id=' || id || ' fee_type=' || fee_type FROM reim_reimbursement WHERE fee_type NOT IN (1,2,3)
UNION ALL SELECT 'ck_reim_state',             'id=' || id || ' state=' || state FROM reim_reimbursement WHERE state NOT BETWEEN 0 AND 4
UNION ALL SELECT 'ck_reim_invoice_count',     'id=' || id || ' invoice_count=' || invoice_count FROM reim_reimbursement WHERE invoice_count < 0
UNION ALL SELECT 'ck_reim_paid_on',           'id=' || id FROM reim_reimbursement WHERE paid_on IS NOT NULL AND paid_on < created_at::date
UNION ALL SELECT 'ck_bank_flow_direction',    'id=' || id || ' direction=' || direction FROM bank_flow WHERE direction NOT IN (1,2)
UNION ALL SELECT 'ck_bank_flow_excluded',     'id=' || id || ' excluded=' || excluded FROM bank_flow WHERE excluded NOT BETWEEN 0 AND 3
UNION ALL SELECT 'ck_bank_flow_src',          'id=' || id || ' src=' || src FROM bank_flow WHERE src NOT BETWEEN 0 AND 4
UNION ALL SELECT 'ck_bank_flow_principal',    'id=' || id || ' principal=' || principal FROM bank_flow WHERE principal IS NOT NULL AND principal < 0
UNION ALL SELECT 'ck_bank_flow_interest',     'id=' || id || ' interest=' || interest FROM bank_flow WHERE interest IS NOT NULL AND interest < 0
UNION ALL SELECT 'ck_bank_flow_match_kind',   'id=' || id || ' kind=' || kind FROM bank_flow_match WHERE kind NOT IN (1,2,3)
UNION ALL SELECT 'ck_bank_flow_match_conf',   'id=' || id || ' conf=' || conf FROM bank_flow_match WHERE conf < 0
UNION ALL SELECT 'ck_cost_amount',            'id=' || id || ' amount=' || amount FROM cost WHERE amount < 0
UNION ALL SELECT 'ck_cost_source',            'id=' || id || ' source=' || source FROM cost WHERE source NOT IN (1,2,3,4,5)
UNION ALL SELECT 'ck_short_loan_draw_amount', 'id=' || id || ' amount=' || amount FROM short_loan_draw WHERE amount <= 0
UNION ALL SELECT 'ck_short_loan_period',      'id=' || id FROM short_loan WHERE start_on IS NOT NULL AND end_on IS NOT NULL AND end_on < start_on
UNION ALL SELECT 'ck_payment_task_kind',      'id=' || id || ' kind=' || kind FROM payment_task WHERE kind NOT IN (1,2)
UNION ALL SELECT 'ck_payment_task_status',    'id=' || id || ' status=' || status FROM payment_task WHERE status NOT IN (0,1,2)
UNION ALL SELECT 'ck_payment_task_amount',    'id=' || id || ' amount=' || amount FROM payment_task WHERE amount < 0
UNION ALL SELECT 'ck_payment_task_batch',     'id=' || id || ' batch=' || batch FROM payment_task WHERE batch NOT IN ('', 'mid', 'end')
UNION ALL SELECT 'ck_cus_customer_status',    'id=' || id || ' status=' || status FROM cus_customer WHERE status NOT IN (0,1)
UNION ALL SELECT 'ck_sup_supplier_status',    'id=' || id || ' status=' || status FROM sup_supplier WHERE status NOT IN (0,1,2)
UNION ALL SELECT 'ck_sup_supplier_capital',   'id=' || id || ' capital=' || registered_capital FROM sup_supplier WHERE registered_capital < 0
UNION ALL SELECT 'ck_sup_supplier_rev_share', 'id=' || id || ' pct=' || revenue_share_pct FROM sup_supplier WHERE revenue_share_pct NOT BETWEEN 0 AND 100
UNION ALL SELECT 'ck_sup_supplier_revenue',   'id=' || id || ' revenue=' || last_year_revenue FROM sup_supplier WHERE last_year_revenue IS NOT NULL AND last_year_revenue < 0
UNION ALL SELECT 'ck_sup_exp_amount',         'id=' || id || ' amount_wan=' || amount_wan FROM sup_exp WHERE amount_wan IS NOT NULL AND amount_wan < 0
UNION ALL SELECT 'ck_cus_contract_period',    'id=' || id FROM cus_contract WHERE from_date IS NOT NULL AND to_date IS NOT NULL AND to_date < from_date
UNION ALL SELECT 'ck_prj_project_period',     'id=' || id || ' code=' || code FROM prj_project WHERE end_on IS NOT NULL AND end_on < start_on
UNION ALL SELECT 'ck_prj_project_accuracy',   'id=' || id || ' accuracy=' || accuracy FROM prj_project WHERE accuracy IS NOT NULL AND (accuracy < 0 OR accuracy > 100)
UNION ALL SELECT 'ck_prj_pricing_ar_price',   'id=' || id || ' ar_price=' || ar_price FROM prj_pricing WHERE ar_price IS NOT NULL AND ar_price < 0
UNION ALL SELECT 'ck_prj_pricing_ap_price',   'id=' || id || ' ap_price=' || ap_price FROM prj_pricing WHERE ap_price IS NOT NULL AND ap_price < 0
UNION ALL SELECT 'ck_prj_pricing_est_qty',    'id=' || id || ' est_qty=' || est_qty FROM prj_pricing WHERE est_qty < 0
UNION ALL SELECT 'ck_prj_pricing_done_qty',   'id=' || id || ' done_qty=' || done_qty FROM prj_pricing WHERE done_qty < 0
UNION ALL SELECT 'ck_prj_pricing_headcount',  'id=' || id || ' headcount=' || supplier_headcount FROM prj_pricing WHERE supplier_headcount < 0
UNION ALL SELECT 'ck_asset_item_price',       'id=' || id || ' price=' || price FROM asset_item WHERE price IS NOT NULL AND price < 0
UNION ALL SELECT 'ck_asset_item_warranty',    'id=' || id FROM asset_item WHERE buy_on IS NOT NULL AND warranty_to IS NOT NULL AND warranty_to < buy_on
UNION ALL SELECT 'ck_admin_stock_item_safe_qty','id=' || id || ' safe_qty=' || safe_qty FROM admin_stock_item WHERE safe_qty < 0
UNION ALL SELECT 'ck_admin_stock_flow_kind',  'id=' || id || ' kind=' || kind FROM admin_stock_flow WHERE kind NOT IN (1,2,3,4)
UNION ALL SELECT 'ck_admin_stock_flow_price', 'id=' || id || ' price=' || price FROM admin_stock_flow WHERE price < 0
UNION ALL SELECT 'ck_admin_visit_n',          'id=' || id || ' n=' || n FROM admin_visit WHERE n < 1
UNION ALL SELECT 'ck_admin_visit_stay',       'id=' || id FROM admin_visit WHERE out_at IS NOT NULL AND out_at < in_at
UNION ALL SELECT 'ck_exam_sheet_state',       'id=' || id || ' state=' || state FROM exam_sheet WHERE state NOT IN (0,1,2)
UNION ALL SELECT 'ck_exam_sheet_score',       'id=' || id FROM exam_sheet WHERE (obj_score IS NOT NULL AND obj_score < 0) OR (subj_score IS NOT NULL AND subj_score < 0) OR (score IS NOT NULL AND score < 0)
UNION ALL SELECT 'ck_exam_sheet_counts',      'id=' || id FROM exam_sheet WHERE blanks < 0 OR wrongs < 0
UNION ALL SELECT 'ck_exam_sheet_attempt',     'id=' || id || ' attempt=' || attempt FROM exam_sheet WHERE attempt < 1
UNION ALL SELECT 'ck_exam_sheet_submit',      'id=' || id FROM exam_sheet WHERE submit_at IS NOT NULL AND submit_at < start_at;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM _violations) THEN
        RAISE EXCEPTION 'V179 存量预检: % 行越界, 枚举/负值无自愈口径须人工定夺后重跑。明细(最多20条): %',
            (SELECT count(*) FROM _violations),
            (SELECT string_agg(gate || ' → ' || detail, ' ; ') FROM
                (SELECT gate, detail FROM _violations ORDER BY gate, detail LIMIT 20) t);
    END IF;
END $$;

-- ---------- ② 建闸 (结算域) ----------
ALTER TABLE settle_apply ADD CONSTRAINT ck_settle_apply_pay_way CHECK (pay_way IN (1,2,3));
ALTER TABLE settle_apply ADD CONSTRAINT ck_settle_apply_status CHECK (status BETWEEN 0 AND 6);
ALTER TABLE settle_apply ADD CONSTRAINT ck_settle_apply_settled_at CHECK (settled_at IS NULL OR settled_at >= created_at);
ALTER TABLE settle_apply_line ADD CONSTRAINT ck_settle_apply_line_qty CHECK (qty >= 0);
ALTER TABLE settle_apply_line ADD CONSTRAINT ck_settle_apply_line_price CHECK (price IS NULL OR price >= 0);
ALTER TABLE settle_apply_line ADD CONSTRAINT ck_settle_apply_line_amount CHECK (amount >= 0);
ALTER TABLE settle_apply_line ADD CONSTRAINT ck_settle_apply_line_coef CHECK (coef BETWEEN 0 AND 100);
ALTER TABLE settle_apply_step ADD CONSTRAINT ck_settle_apply_step_action CHECK (action BETWEEN 0 AND 6);
-- 值域 0~7: V15 列注释 0~5 + 供应商发起链扩 6 待财务审批/7 (SettleMapping.BILL_STATE_TEXT 八态, SettleFactory:139 生产写 6)
ALTER TABLE settle_bill ADD CONSTRAINT ck_settle_bill_status CHECK (status BETWEEN 0 AND 7);
ALTER TABLE settle_bill ADD CONSTRAINT ck_settle_bill_amount CHECK (amount >= 0);

-- 建闸 (财务/报销域)
ALTER TABLE fin_invoice ADD CONSTRAINT ck_fin_invoice_direction CHECK (direction IN (1,2));
ALTER TABLE fin_invoice ADD CONSTRAINT ck_fin_invoice_deduct_type CHECK (deduct_type IN (1,2,3));
ALTER TABLE fin_invoice ADD CONSTRAINT ck_fin_invoice_pay_state CHECK (pay_state IN (0,1,2));
ALTER TABLE fin_receivable ADD CONSTRAINT ck_fin_receivable_status CHECK (status IN (0,1,2));
ALTER TABLE fin_ar_dunning ADD CONSTRAINT ck_fin_ar_dunning_method CHECK (method IN (1,2,3,4));
-- fee_type 3=研发项目档 (ReimQueryTest 夹具/读侧实档; V18 列注释 1~2 过时)
ALTER TABLE reim_reimbursement ADD CONSTRAINT ck_reim_fee_type CHECK (fee_type IN (1,2,3));
ALTER TABLE reim_reimbursement ADD CONSTRAINT ck_reim_state CHECK (state BETWEEN 0 AND 4);
ALTER TABLE reim_reimbursement ADD CONSTRAINT ck_reim_invoice_count CHECK (invoice_count >= 0);
ALTER TABLE reim_reimbursement ADD CONSTRAINT ck_reim_paid_on CHECK (paid_on IS NULL OR paid_on >= created_at::date);

-- 建闸 (银行流水/成本/付款域)
ALTER TABLE bank_flow ADD CONSTRAINT ck_bank_flow_direction CHECK (direction IN (1,2));
ALTER TABLE bank_flow ADD CONSTRAINT ck_bank_flow_excluded CHECK (excluded BETWEEN 0 AND 3);
ALTER TABLE bank_flow ADD CONSTRAINT ck_bank_flow_src CHECK (src BETWEEN 0 AND 4);
ALTER TABLE bank_flow ADD CONSTRAINT ck_bank_flow_principal CHECK (principal IS NULL OR principal >= 0);
ALTER TABLE bank_flow ADD CONSTRAINT ck_bank_flow_interest CHECK (interest IS NULL OR interest >= 0);
-- kind 3=无单据表态 (BankMatchWriteService noDoc 路径, 生产写档; V19 列注释 1~2 过时)
ALTER TABLE bank_flow_match ADD CONSTRAINT ck_bank_flow_match_kind CHECK (kind IN (1,2,3));
ALTER TABLE bank_flow_match ADD CONSTRAINT ck_bank_flow_match_conf CHECK (conf >= 0);
ALTER TABLE cost ADD CONSTRAINT ck_cost_amount CHECK (amount >= 0);
-- source 5=工资代付: V19 列注释只写 1~4 已过时, CostEntity 注释明示 5 为本仓扩展 (契约 §5-B)
ALTER TABLE cost ADD CONSTRAINT ck_cost_source CHECK (source IN (1,2,3,4,5));
ALTER TABLE short_loan_draw ADD CONSTRAINT ck_short_loan_draw_amount CHECK (amount > 0);
ALTER TABLE short_loan ADD CONSTRAINT ck_short_loan_period CHECK (start_on IS NULL OR end_on IS NULL OR end_on >= start_on);
ALTER TABLE payment_task ADD CONSTRAINT ck_payment_task_kind CHECK (kind IN (1,2));
ALTER TABLE payment_task ADD CONSTRAINT ck_payment_task_status CHECK (status IN (0,1,2));
ALTER TABLE payment_task ADD CONSTRAINT ck_payment_task_amount CHECK (amount >= 0);
ALTER TABLE payment_task ADD CONSTRAINT ck_payment_task_batch CHECK (batch IN ('', 'mid', 'end'));

-- 建闸 (客户/供应商/合同域)
ALTER TABLE cus_customer ADD CONSTRAINT ck_cus_customer_status CHECK (status IN (0,1));
-- status 2=待供应商完善壳档 (SupplierMapping.STATE_TEXT 三档; V9 列注释只写 0/1 过时)
ALTER TABLE sup_supplier ADD CONSTRAINT ck_sup_supplier_status CHECK (status IN (0,1,2));
ALTER TABLE sup_supplier ADD CONSTRAINT ck_sup_supplier_capital CHECK (registered_capital >= 0);
ALTER TABLE sup_supplier ADD CONSTRAINT ck_sup_supplier_rev_share CHECK (revenue_share_pct BETWEEN 0 AND 100);
ALTER TABLE sup_supplier ADD CONSTRAINT ck_sup_supplier_revenue CHECK (last_year_revenue IS NULL OR last_year_revenue >= 0);
ALTER TABLE sup_exp ADD CONSTRAINT ck_sup_exp_amount CHECK (amount_wan IS NULL OR amount_wan >= 0);
ALTER TABLE cus_contract ADD CONSTRAINT ck_cus_contract_period CHECK (from_date IS NULL OR to_date IS NULL OR to_date >= from_date);

-- 建闸 (项目/计价域)
ALTER TABLE prj_project ADD CONSTRAINT ck_prj_project_period CHECK (end_on IS NULL OR end_on >= start_on);
ALTER TABLE prj_project ADD CONSTRAINT ck_prj_project_accuracy CHECK (accuracy IS NULL OR accuracy BETWEEN 0 AND 100);
ALTER TABLE prj_pricing ADD CONSTRAINT ck_prj_pricing_ar_price CHECK (ar_price IS NULL OR ar_price >= 0);
ALTER TABLE prj_pricing ADD CONSTRAINT ck_prj_pricing_ap_price CHECK (ap_price IS NULL OR ap_price >= 0);
ALTER TABLE prj_pricing ADD CONSTRAINT ck_prj_pricing_est_qty CHECK (est_qty >= 0);
ALTER TABLE prj_pricing ADD CONSTRAINT ck_prj_pricing_done_qty CHECK (done_qty >= 0);
ALTER TABLE prj_pricing ADD CONSTRAINT ck_prj_pricing_headcount CHECK (supplier_headcount >= 0);

-- 建闸 (资产/行政/考试域)
ALTER TABLE asset_item ADD CONSTRAINT ck_asset_item_price CHECK (price IS NULL OR price >= 0);
ALTER TABLE asset_item ADD CONSTRAINT ck_asset_item_warranty CHECK (buy_on IS NULL OR warranty_to IS NULL OR warranty_to >= buy_on);
ALTER TABLE admin_stock_item ADD CONSTRAINT ck_admin_stock_item_safe_qty CHECK (safe_qty >= 0);
ALTER TABLE admin_stock_flow ADD CONSTRAINT ck_admin_stock_flow_kind CHECK (kind IN (1,2,3,4));
ALTER TABLE admin_stock_flow ADD CONSTRAINT ck_admin_stock_flow_price CHECK (price >= 0);
ALTER TABLE admin_visit ADD CONSTRAINT ck_admin_visit_n CHECK (n >= 1);
ALTER TABLE admin_visit ADD CONSTRAINT ck_admin_visit_stay CHECK (out_at IS NULL OR out_at >= in_at);
ALTER TABLE exam_sheet ADD CONSTRAINT ck_exam_sheet_state CHECK (state IN (0,1,2));
ALTER TABLE exam_sheet ADD CONSTRAINT ck_exam_sheet_score CHECK ((obj_score IS NULL OR obj_score >= 0) AND (subj_score IS NULL OR subj_score >= 0) AND (score IS NULL OR score >= 0));
ALTER TABLE exam_sheet ADD CONSTRAINT ck_exam_sheet_counts CHECK (blanks >= 0 AND wrongs >= 0);
ALTER TABLE exam_sheet ADD CONSTRAINT ck_exam_sheet_attempt CHECK (attempt >= 1);
ALTER TABLE exam_sheet ADD CONSTRAINT ck_exam_sheet_submit CHECK (submit_at IS NULL OR submit_at >= start_at);

-- 语义非自明的闸补列级说明 (其余闸值域见各列既有 COMMENT)
COMMENT ON CONSTRAINT ck_settle_apply_line_coef ON settle_apply_line IS '结算系数% 0~100 缺省100 (V34:26 注释口径; 服务端 STL-0011 同闸)';
COMMENT ON CONSTRAINT ck_payment_task_batch ON payment_task IS '拆批: 空=不拆 mid/end (V19:237 注释口径)';
COMMENT ON CONSTRAINT ck_settle_apply_settled_at ON settle_apply IS '已结算时点不早于创建时点';
COMMENT ON CONSTRAINT ck_reim_paid_on ON reim_reimbursement IS '打款日不早于创建日 (date/timestamptz 双型, 按会话时区取日期)';

-- V50 (AB1, 批次8 资产看板与维修记录, oa-src 2026-10-16 八笔同步): 四件
--   ① asset_repair 新表: 维修记录 (一台资产多次送修各一行);
--      资产关联口径 = asset_code (对齐 asset_log.asset_code, 非 id);
--      状态两档 维修中/已完成; 费用只登记不对账;
--      唯一写入口 = 维修申请单批完的钩子落账 (AB6), 不开放手工登记 (手工需求走「代提」);
--      完成闭环 = 「修复」流转登记时同事务把该资产未完成维修记录置已完成+完成日 (AB2);
--   ② asset_log 增 due_on / src_inst 两列: due_on 非空 = 领用/调拨带预计归还日期 = 租借在外;
--      在外状态由流转记录现算 (归还/报废/丢失清, 送修不清), 列注释指路, 不落状态列;
--   ③ asset_item 增 consumable: 是否易耗品; 存量一律按否, 不回填不清洗 (V44 lease 同款口径);
--   ④ flow_form 增 cat: 表单业务分类; 存量 NULL, 读侧归「其他」。
--   划界: 维修记录无手工写端点 (裁决①); 看板读侧/现算逻辑全部在后续单元, 本迁移只动库。

-- ---------------------------------------------------------------------
-- ① 维修记录 asset_repair
-- ---------------------------------------------------------------------
CREATE TABLE asset_repair (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    asset_code VARCHAR(32)   NOT NULL, -- 资产编码 (asset_item.code, 对齐 asset_log.asset_code)
    sent_at    DATE          NOT NULL, -- 送修日
    vendor     VARCHAR(200),           -- 维修商
    fee        NUMERIC(16,2),          -- 费用, 只登记不对账
    state      VARCHAR(16)   NOT NULL, -- 维修中/已完成 两档
    done_on    DATE,                   -- 完成日 (标完成必须填)
    note       VARCHAR(500),
    files      JSONB         NOT NULL DEFAULT '[]', -- 附件对象数组 (flow_instance 同款惯例)
    src_inst   VARCHAR(50),            -- 来源审批单 code (flow_instance.code); 手工登记为空, 现状只走钩子
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_asset_repair ON asset_repair (asset_code, id DESC);
COMMENT ON TABLE asset_repair IS '资产维修记录 (批次8 AB1, oa-src 10-16 同步): 一台资产多次送修各一行; 状态两档 维修中/已完成; 费用只登记不对账; 唯一写入口=维修申请单批完的钩子落账 (AB6), 不开放手工登记 (手工需求走「代提」=表单带申请人字段代填发起)';
COMMENT ON COLUMN asset_repair.asset_code IS '资产编码 (asset_item.code); 关联口径=asset_code 非 id, 对齐 asset_log.asset_code';
COMMENT ON COLUMN asset_repair.sent_at IS '送修日 (维修申请单单据填的日期, 非审批时刻)';
COMMENT ON COLUMN asset_repair.vendor IS '维修商';
COMMENT ON COLUMN asset_repair.fee IS '费用 (元); 只登记不对账, 不进财务链';
COMMENT ON COLUMN asset_repair.state IS '状态两档: 维修中/已完成; 完成=「修复」流转登记时同事务回写 (AB2)';
COMMENT ON COLUMN asset_repair.done_on IS '完成日; state=已完成 时必非空 (库级 CHECK 钉死)';
COMMENT ON COLUMN asset_repair.note IS '备注';
COMMENT ON COLUMN asset_repair.files IS '附件对象数组 JSONB';
COMMENT ON COLUMN asset_repair.src_inst IS '来源审批单 code (flow_instance.code); 唯一写入口=维修申请单钩子, 恒非空';

ALTER TABLE asset_repair ADD CONSTRAINT ck_asset_repair_state
    CHECK (state IN ('维修中', '已完成'));
COMMENT ON CONSTRAINT ck_asset_repair_state ON asset_repair IS '状态值域两档: 维修中/已完成 (V50 AB1)';

ALTER TABLE asset_repair ADD CONSTRAINT ck_asset_repair_done_on
    CHECK (state <> '已完成' OR done_on IS NOT NULL);
COMMENT ON CONSTRAINT ck_asset_repair_done_on ON asset_repair IS '标完成必须填完成日 (V50 AB1); 维修中允许 done_on 空也要置空 (读侧现算看 state 不看 done_on)';

-- ---------------------------------------------------------------------
-- ② asset_log 增两列: due_on / src_inst
-- ---------------------------------------------------------------------
ALTER TABLE asset_log ADD COLUMN IF NOT EXISTS due_on   DATE;
ALTER TABLE asset_log ADD COLUMN IF NOT EXISTS src_inst VARCHAR(50);

COMMENT ON COLUMN asset_log.due_on IS '预计归还日期; 领用/调拨流转带此列非空 = 租借在外 (V50 AB1); 在外状态由流转现算: 归还/报废/丢失清, 送修不清 (读侧现算逻辑, 见台账读侧)';
COMMENT ON COLUMN asset_log.src_inst IS '落账来源审批单 code (flow_instance.code) 留痕 (V50 AB1); 手工登记的流转为空';

-- ---------------------------------------------------------------------
-- ③ asset_item 增 consumable
-- ---------------------------------------------------------------------
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS consumable BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN asset_item.consumable IS '是否易耗品: TRUE=易耗品, FALSE=固定资产 (V50 AB1); 存量一律按否, 不回填不清洗 (V44 lease 同款口径); 看板交叉维度不进总数, 只作脚注';

-- ---------------------------------------------------------------------
-- ④ flow_form 增 cat
-- ---------------------------------------------------------------------
ALTER TABLE flow_form ADD COLUMN IF NOT EXISTS cat VARCHAR(32);
COMMENT ON COLUMN flow_form.cat IS '表单业务分类 (V50 AB1): 新建必选, 值域常量单源 (前端 FORM_CATS + server 值域校验); 存量 NULL, 读侧归「其他」';

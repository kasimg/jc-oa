-- AS6 资产字段集改造 (oa-src 2792ce9 甲方拍板「这一件是什么、归谁、够不够」四件):
--   ① 是否租赁 lease (BOOLEAN; NULL/FALSE=购买, TRUE=租赁) + ② 到期时间分两键 lease_to/use_to ——
--   界面上只有一个日期框, 标签跟「是否租赁」变 (租赁→租赁到期时间/购买→使用到期时间), 库里分两列存:
--   这一栏的意思跟着来源变, 混在一列里以后谁也说不清当初填的是哪个。
--   老「保修至」warranty_to 停止读写、不借它的壳 (借壳会把保修日期当到期时间显示), 存量不清洗 ——
--   列保留 (历史数据在库), 实体/出参/入参/导入全链不再触碰。存量无 lease 一律按「购买」理解, 不回填数据。
--   ⑤ 库存预警配置表 asset_warn_cfg: 一行一个资产类别 ↔ 最低值; 只存配置、本轮不做任何展示。
--   不塞进字典条目: 字典谁都能改、预警值归 asset.edit, 两套写权限挂同一行迟早互相踩;
--   行键用类别编码 (dict_value, 名称随时能改, 按名称存等于改名就丢配置);
--   min_qty NULL = 不预警 (存 0 会被读成「低于 0 才提醒」, 那是永不触发的假配置);
--   字典里删掉的类别保存时一并清行 (由写端点按提交集同步)。

ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS lease    BOOLEAN;
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS lease_to DATE;
ALTER TABLE asset_item ADD COLUMN IF NOT EXISTS use_to   DATE;

COMMENT ON COLUMN asset_item.lease IS '是否租赁: TRUE=租赁, FALSE/NULL=购买 (存量老档一律按购买理解, AS6)';
COMMENT ON COLUMN asset_item.lease_to IS '租赁到期时间 (lease=TRUE 时界面上那个日期框落的键, AS6)';
COMMENT ON COLUMN asset_item.use_to IS '使用到期时间 (lease=FALSE/NULL 时界面上那个日期框落的键, AS6)';

CREATE TABLE IF NOT EXISTS asset_warn_cfg (
    asset_cat  VARCHAR(48)  PRIMARY KEY,  -- 类别编码 (sys_dict_data.dict_value, assetCat keyed 行的码), 不是中文名
    min_qty    INT,                       -- 最低值 (件); NULL = 不预警 (不是 0)
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by VARCHAR(64)
);
COMMENT ON TABLE asset_warn_cfg IS '固定资产库存预警阈值, 一行一个资产类别 (AS6, oa-src 2792ce9 ④同型): 配置表不是事实表, 字典删类后保存时随之清行; 本轮只存配置不做展示';
COMMENT ON COLUMN asset_warn_cfg.min_qty IS '最低值, NULL = 该类别不设预警 (不是 0)';

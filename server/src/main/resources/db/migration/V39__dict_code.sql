-- 字典条目英文标识 (CT1, 问题汇总 :82-95): sys_dict_data 加 dict_code 列。
-- 口径 (oa-src 3c97569): 标识格式 = 英文+数字+-+_, 最长 32; 可空 —— 存量行不动 (新列全 NULL),
-- 历史项由前端抽屉补填; 资产编码新规则 (AS3/CT3) 依赖此列, 空标识拒发号。
-- 标识与 dict_value 分列: dict_value 是「同 label 保留原内部码」的覆写保留轨 (payWay 的 MONTHLY_MID 等),
-- dict_code 是用户可见可补填的英文标识, 两者语义不同不可混用。
ALTER TABLE sys_dict_data ADD COLUMN dict_code VARCHAR(32);

-- 同字典内标识唯一 (排除逻辑删与空标识; 应用层 SYS-0054 查重的 DB 兜底, 风格照 V32 两条 partial uk)
CREATE UNIQUE INDEX uk_sys_dict_data_type_code ON sys_dict_data (dict_type, dict_code)
    WHERE NOT deleted AND dict_code IS NOT NULL;
COMMENT ON INDEX uk_sys_dict_data_type_code IS 'CT1: 同字典内英文标识唯一 (排除逻辑删/空标识; 应用层 SYS-0054 的 DB 兜底)';
COMMENT ON COLUMN sys_dict_data.dict_code IS '英文标识 (CT1): 资产编码取号源, 空=未补填, 不参与 {t,v} 内部码轨';

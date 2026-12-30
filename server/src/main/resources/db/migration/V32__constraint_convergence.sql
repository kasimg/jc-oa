-- =====================================================================
-- V32__constraint_convergence.sql — E1 交付后约束收口 (S 线独占号段, 三条)
--   * sys_channel.name 补唯一 (D-sys 契约 §6: channelCreate 名称查重仅应用层,
--     并发可建同名 → 前端 :key="name" 撞 key)
--   * sys_dict_data 补 (dict_type, dict_value) 唯一 (同上: SYS-0033 无 DB 兜底)
--   * cus_customer 唯一约束排除逻辑删行 (D-cust 契约 §5-C1: 全表 UNIQUE 会让
--     将来删除的同名档永久占位)
-- 三条一律 partial index WHERE NOT deleted, 与 V1 uk_sys_dict_type 同风格:
--   dictSave 是「旧行逻辑删 + 新行插入」全量覆写语义, 全表唯一会直接打断保存链。
-- =====================================================================

-- ① 渠道名称唯一 (仅未删行)
CREATE UNIQUE INDEX uk_sys_channel_name ON sys_channel (name) WHERE NOT deleted;
COMMENT ON INDEX uk_sys_channel_name IS 'E1: 渠道名唯一 (排除逻辑删; 应用层 SYS-0032 的 DB 兜底)';

-- ② 字典「类型 + 枚举值」唯一 (仅未删行)
CREATE UNIQUE INDEX uk_sys_dict_data_type_value ON sys_dict_data (dict_type, dict_value) WHERE NOT deleted;
COMMENT ON INDEX uk_sys_dict_data_type_value IS 'E1: 同字典内枚举值唯一 (排除逻辑删; 应用层 SYS-0033 的 DB 兜底)';

-- ③ 客户名称/代号唯一改为 partial (仅未删行), 语义与 V8 全表 UNIQUE 对未删档等价
ALTER TABLE cus_customer DROP CONSTRAINT uk_cus_customer_name;
ALTER TABLE cus_customer DROP CONSTRAINT uk_cus_customer_code;
CREATE UNIQUE INDEX uk_cus_customer_name ON cus_customer (name) WHERE NOT deleted;
CREATE UNIQUE INDEX uk_cus_customer_code ON cus_customer (code) WHERE NOT deleted;
COMMENT ON INDEX uk_cus_customer_name IS 'E1: 客户名唯一 (排除逻辑删, 原 V8 全表 UNIQUE)';
COMMENT ON INDEX uk_cus_customer_code IS 'E1: 客户代号唯一 (排除逻辑删, 原 V8 全表 UNIQUE)';

-- =====================================================================
-- V283__payroll_retire_legacy_rules.sql — 计薪老规则退役 (方案 D2/D8/D13/D17)
--   背景: 系统未上线, 薪资组「计算口径」两档 (1 原站通用 / 2 甲方 v7 细则) 并存的历史包袱砍掉,
--   全系统只剩甲方 v7 细则一套规则。
--   1) hros_sal_group 删三列: calc_standard (V229 计算口径) / calc_mode (V152 计算方式) /
--      month_days_mode (V152 月计薪时长); custom_days 保留 (计时工资月计薪工时回落值, 缺省 21.75)。
--   2) 计算类型 2「考勤折算」项目退市: 先摘引用 (模板 item_ids / 月度单 item_values /
--      统计(合计) 的 calc_config.statSourceItemIds), 再项目行软删 —— 按仓内先例软删不硬删;
--      配置同时清成 {} (方案 D17); value_kind 归一为 1 (下表 CHECK 去掉 2, 软删行也须满足约束)。
--   3) 项目配置存库形状对齐: 新 DTO 已无 deduct 字段且读配置严格拒绝未知字段, 而老写侧把 null
--      字段也落库 (存量实测有 deduct: null 行) —— 全表摘除该键, 否则升级后项目/月度单读面整页报错。
--   4) 不重算已生成月度单 (方案 D13): 合计三列 (gross/net/taxable) 数字不动, 只摘「考勤折算」列。
--   口径: append-only 新迁移; jsonb 数组按原序摘除。类型非 array 的值整段跳过 (不静默删元素,
--   读面严格口径照旧会炸 = 数据异常须人工处置); 数组元素为非数字文本时强转报错而非静默丢列。
-- =====================================================================

ALTER TABLE hros_sal_group
    DROP COLUMN calc_standard,
    DROP COLUMN calc_mode,
    DROP COLUMN month_days_mode;

-- 1. 模板列定义 (item_ids = 项目 id 字符串有序数组): 按原序摘除类型 2 项目
UPDATE hros_sal_template t
   SET item_ids = COALESCE((
        SELECT jsonb_agg(e.val ORDER BY e.ord)
          FROM jsonb_array_elements_text(t.item_ids) WITH ORDINALITY AS e(val, ord)
         WHERE e.val::bigint
               NOT IN (SELECT id FROM hros_sal_item WHERE value_kind = 2)), '[]'::jsonb)
 WHERE jsonb_typeof(t.item_ids) = 'array'
   AND EXISTS (
        SELECT 1 FROM jsonb_array_elements_text(t.item_ids) e(val)
         WHERE e.val::bigint
               IN (SELECT id FROM hros_sal_item WHERE value_kind = 2));

-- 2. 月度单列值快照 (item_values = [{itemId,itemName,valueKind,amount,...}]): 按原序摘除类型 2 列
UPDATE hros_sal_monthly m
   SET item_values = COALESCE((
        SELECT jsonb_agg(e.elem ORDER BY e.ord)
          FROM jsonb_array_elements(m.item_values) WITH ORDINALITY AS e(elem, ord)
         WHERE (e.elem->>'itemId')::bigint
               NOT IN (SELECT id FROM hros_sal_item WHERE value_kind = 2)), '[]'::jsonb)
 WHERE jsonb_typeof(m.item_values) = 'array'
   AND EXISTS (
        SELECT 1 FROM jsonb_array_elements(m.item_values) e(elem)
         WHERE (e.elem->>'itemId')::bigint
               IN (SELECT id FROM hros_sal_item WHERE value_kind = 2));

-- 3. 统计(合计) 源引用 (calc_config.statSourceItemIds = 项目 id 数字数组): 按原序摘除
UPDATE hros_sal_item i
   SET calc_config = jsonb_set(i.calc_config, '{statSourceItemIds}', COALESCE((
        SELECT jsonb_agg(v.val ORDER BY v.ord)
          FROM jsonb_array_elements(i.calc_config->'statSourceItemIds') WITH ORDINALITY AS v(val, ord)
         WHERE (v.val #>> '{}')::bigint
               NOT IN (SELECT id FROM hros_sal_item WHERE value_kind = 2)), '[]'::jsonb))
 WHERE i.calc_config ? 'statSourceItemIds'
   AND jsonb_typeof(i.calc_config->'statSourceItemIds') = 'array'
   AND EXISTS (
        SELECT 1 FROM jsonb_array_elements(i.calc_config->'statSourceItemIds') v(val)
         WHERE (v.val #>> '{}')::bigint
               IN (SELECT id FROM hros_sal_item WHERE value_kind = 2));

-- 4. 项目配置形状对齐: 全表摘除老规则扣额键 (老写侧 null 字段也落库; 读侧严格拒未知字段)
UPDATE hros_sal_item
   SET calc_config = calc_config - 'deduct'
 WHERE calc_config ? 'deduct';

-- 5. 类型 2 项目行软删 + 配置清空 + 类型位归一 (CHECK 去掉 2 后存量行也须合法)
UPDATE hros_sal_item
   SET deleted = TRUE, calc_config = '{}'::jsonb, value_kind = 1
 WHERE value_kind = 2;

-- 6. 值域: 1 固定 / 3 个税手填 / 4~8 新规则 / 9 超量 / 10 入职折算 / 11 比例×基数 / 12 计时 / 13 统计
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13));

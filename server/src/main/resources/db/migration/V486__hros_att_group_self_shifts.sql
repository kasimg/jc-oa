-- 排班制考勤组可自选班次配置 (App 空排班日自助选班):
-- JSON 字符串数组存班次 id, 空 = 全部工作班可选 (兼容旧组), 非空 = 仅这些工作班可见/可选;
-- 仅排班制组生效, 非排班制组保存时强制写回 '[]'。
ALTER TABLE hros_att_group
    ADD COLUMN self_shift_ids JSONB NOT NULL DEFAULT '[]'::jsonb;

COMMENT ON COLUMN hros_att_group.self_shift_ids IS
    '可自选班次 id 集 (JSON 字符串数组; 空=全部工作班可选; 仅排班制组生效)';
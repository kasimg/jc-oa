-- V313 考勤组挂打卡点 (2026-11-26): 组绑定适用打卡点集, 员工打卡取所属组点集内最近点/WiFi 命中。
-- 照 scope_department_ids JSONB 形状 (JsonbTypeHandler 直存字符串数组); NULL/空 = 跟随全局全量
-- (照 V258 补卡上限「未配回落」语义, 存量组行为不变); 已配按集过滤, 集过滤为空 = NO_CARD_POINT 拒。

ALTER TABLE hros_att_group ADD COLUMN card_point_ids JSONB;
COMMENT ON COLUMN hros_att_group.card_point_ids IS '适用打卡点 id 集 (JSON 字符串数组; NULL/空=跟随全局全量, V313 考勤组挂打卡点)';
-- V297 打卡 WiFi 多地点联动 (2026-11-26): 打卡点↔组织工作地点链接 + WiFi↔打卡点链接。
-- 拓扑「联动不合并」: 考勤台账保留, 加两根引用列 (台账语义, 不做存在性校验/外键, 照 card_point_id
-- 流水引用先例); 组织工作地点页签成打卡配置统一管理面。WiFi 真 BSSID 校验接入 App 打卡判定。

-- ① 打卡点 → 组织工作地点 引用列
ALTER TABLE hros_att_card_point ADD COLUMN work_place_id BIGINT;
CREATE INDEX idx_hros_att_card_point_work_place ON hros_att_card_point (work_place_id);
COMMENT ON COLUMN hros_att_card_point.work_place_id IS '组织工作地点引用 (hros_work_place.id, 台账语义可空; 组织页签打卡配置联动)';

-- ② 打卡 WiFi → 打卡点 引用列 (一地点多 WiFi)
ALTER TABLE hros_att_card_wifi ADD COLUMN card_point_id BIGINT;
CREATE INDEX idx_hros_att_card_wifi_point ON hros_att_card_wifi (card_point_id);
COMMENT ON COLUMN hros_att_card_wifi.card_point_id IS '所属打卡点引用 (hros_att_card_point.id, 台账语义可空; App WiFi 匹配仅取非空行)';

-- ③ 种子工作地点「公司总部」并链接既有打卡点 (幂等; 区划 GB/T 2260 江苏 320000, 市不限)
INSERT INTO hros_work_place (name, address, province_id, city_id, sort)
SELECT '公司总部', '公司总部', '320000', NULL, 0
 WHERE NOT EXISTS (SELECT 1 FROM hros_work_place WHERE name = '公司总部' AND deleted = FALSE);

UPDATE hros_att_card_point SET work_place_id =
    (SELECT id FROM hros_work_place WHERE name = '公司总部' AND deleted = FALSE ORDER BY id LIMIT 1)
 WHERE name = '公司总部' AND deleted = FALSE AND work_place_id IS NULL;
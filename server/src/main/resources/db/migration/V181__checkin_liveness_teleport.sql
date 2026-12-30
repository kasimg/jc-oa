-- 打卡二刀: 静态活体检测落列。活体结论与 face_pass 同口径 ——
-- NULL = 未执行 (未配置/技术故障/预检无照片), 不参与判定; TRUE = 通过; FALSE = 未通过 (拒绝)。
ALTER TABLE hros_checkin_record ADD COLUMN liveness_pass BOOLEAN;
COMMENT ON COLUMN hros_checkin_record.liveness_pass IS '静态活体检测结论 (未执行 = NULL 不参与判定; FALSE = 拒绝级 LIVENESS_FAIL)';

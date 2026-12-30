-- =====================================================================
-- V453__base_operating_attendance_group_seal.sql — 基地纯净考勤组与整组封账基地归属固化 (ticket 02)
--   * hros_att_group.base_id: 考勤组所属基地（NULL=总部/保密区考勤组，非空=纯净单基地考勤组）
--   * hros_att_group_month.base_id: 整组封账时刻固化的基地归属（历史查询与导出按此固化归属鉴权）
-- =====================================================================

ALTER TABLE hros_att_group
    ADD COLUMN IF NOT EXISTS base_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_hros_att_group_base
    ON hros_att_group (base_id) WHERE deleted = FALSE AND base_id IS NOT NULL;

COMMENT ON COLUMN hros_att_group.base_id IS
    '归属基地 id（base_info.id；NULL=总部/保密区考勤组，非空=纯净单基地考勤组）';

ALTER TABLE hros_att_group_month
    ADD COLUMN IF NOT EXISTS base_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_hros_att_group_month_base
    ON hros_att_group_month (base_id) WHERE deleted = FALSE AND base_id IS NOT NULL;

COMMENT ON COLUMN hros_att_group_month.base_id IS
    '封账时刻固化的基地归属 id（base_info.id；NULL=总部/保密区；历史查询与导出按此固化归属鉴权）';

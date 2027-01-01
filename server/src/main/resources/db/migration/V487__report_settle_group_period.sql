-- 日报结算按考勤组建月头 + 周期口径 (2026-12):
-- 原 report_settle_month 一自然月一条 (全公司); 改为 (att_group_id, stat_year, stat_month) 唯一,
-- 各考勤组独立重算/确认/微调; 保密区排班制组的窗口由代码按 21~20 周期计算.
-- 存量数据迁移: 旧月头 (att_group_id IS NULL) 下的人员行按员工当前所属考勤组拆分到对应组月头,
-- 保留状态/调整次数/留痕/确认信息; 找不到当前考勤组的旧行留在原"未分组"月头 (不再展示/消费).

ALTER TABLE report_settle_month
    ADD COLUMN att_group_id BIGINT;

COMMENT ON COLUMN report_settle_month.att_group_id IS
    '所属考勤组 (hros_att_group.id; 按组独立结算; NULL = 旧未分组兼容月头)';

DROP INDEX IF EXISTS uk_report_settle_month;

CREATE TEMP TABLE _report_settle_split AS
SELECT DISTINCT
       m.id AS old_id, m.stat_year, m.stat_month, m.status, m.recalc_at, m.recalc_by,
       m.confirm_at, m.confirm_by, m.created_by, m.created_at, m.updated_by, m.updated_at,
       gm.group_id
  FROM report_settle_month m
  JOIN report_settle_row sr ON sr.settle_id = m.id AND sr.deleted = FALSE
  JOIN LATERAL (
       SELECT gm0.group_id
         FROM hros_att_group_member gm0
        WHERE gm0.employee_id = sr.employee_id AND gm0.deleted = FALSE
        ORDER BY gm0.id DESC
        LIMIT 1
  ) gm ON TRUE
 WHERE m.deleted = FALSE AND m.att_group_id IS NULL;

DO $$
DECLARE
    r RECORD;
    new_id BIGINT;
BEGIN
    FOR r IN SELECT * FROM _report_settle_split LOOP
        INSERT INTO report_settle_month (att_group_id, stat_year, stat_month, status, recalc_at,
            recalc_by, confirm_at, confirm_by, created_by, created_at, updated_by, updated_at)
        VALUES (r.group_id, r.stat_year, r.stat_month, r.status, r.recalc_at, r.recalc_by,
            r.confirm_at, r.confirm_by, r.created_by, r.created_at, r.updated_by, r.updated_at)
        RETURNING id INTO new_id;

        UPDATE report_settle_row sr
           SET settle_id = new_id, updated_at = now()
         WHERE sr.settle_id = r.old_id AND sr.deleted = FALSE
           AND EXISTS (
               SELECT 1
                 FROM hros_att_group_member gm2
                WHERE gm2.employee_id = sr.employee_id AND gm2.deleted = FALSE
                  AND gm2.group_id = r.group_id
           );
    END LOOP;

    -- 微调留痕表是 append-only：不改写历史行；留痕按 row_id 关联迁移后的行，settle_id 保留创建时值

    UPDATE report_settle_month m
       SET deleted = TRUE, updated_at = now()
     WHERE m.deleted = FALSE AND m.att_group_id IS NULL
       AND NOT EXISTS (
           SELECT 1 FROM report_settle_row sr
            WHERE sr.settle_id = m.id AND sr.deleted = FALSE
       );
END $$;

-- ddl-ok: 迁移临时映射表 _report_settle_split 只在本迁移内使用，完成后清理非业务数据
DROP TABLE _report_settle_split;

CREATE UNIQUE INDEX uk_report_settle_month_group
    ON report_settle_month (att_group_id, stat_year, stat_month)
    WHERE deleted = FALSE AND att_group_id IS NOT NULL;

CREATE UNIQUE INDEX uk_report_settle_month_legacy
    ON report_settle_month (stat_year, stat_month)
    WHERE deleted = FALSE AND att_group_id IS NULL;
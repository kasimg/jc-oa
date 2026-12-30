-- =====================================================================
-- V292__att_group_month_seal.sql — 考勤整组封账与计薪联动 (方案 v2 第二刀, D8/D9/D20/D22/D29)
--   1) hros_att_group_month: 「考勤组×月」封账态单一载体 (封账/解封时间、操作人、理由);
--      未删行内唯一 (group_id, stat_year, stat_month)。
--   2) hros_att_group_month_member: 封账时刻名单快照 (在册口径成员定格; 解封不删, 重封重建)。
--   3) hros_sal_group_month: 「考勤组×月」计薪批记录 (最近一次整批计算成功落库时间; 薪资配置行 id
--      为组键, 与 hros_sal_monthly.group_id 同口径)。
--   4) 历史回填 (D22): 按迁移时点员工当前考勤组归属, 逐 (组,月) 看既有月报行——
--      全部 archive_status ≥ 2 → 建已封账行 + 快照; 部分人封过 → 不建封账行 (未封账) 并 NOTICE 清单;
--      无月报行 → 不建。sealed_at 回填取迁移时刻 (计薪封账复核须重算后才通过, 符合 D20 意图)。
--   5) hros_att_monthly 的 archive_status/archived_at/pay_settled_at 停用 (列保留供历史留档)。
--   6) 权限点 attendance.monthly.finance 库内退役 (财务落档下线): sys_role_menu 授权行 →
--      sys_menu 按钮行 → 角色载体 points 数组摘元素 (照 V291 先例)。
-- =====================================================================

CREATE TABLE hros_att_group_month (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id      BIGINT   NOT NULL,             -- hros_att_group
    stat_year     SMALLINT NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month    SMALLINT NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    sealed        BOOLEAN  NOT NULL DEFAULT FALSE, -- 已封账 (解封置 false; 不存在行 = 未封账)
    sealed_at     TIMESTAMPTZ,
    sealed_by     BIGINT,
    unsealed_at   TIMESTAMPTZ,
    unsealed_by   BIGINT,
    unseal_reason VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_group_month
    ON hros_att_group_month (group_id, stat_year, stat_month) WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_group_month IS '考勤组×月封账态 (方案 v2 第二刀; 不存在行 = 未封账; 解封只改 sealed=false)';

CREATE TABLE hros_att_group_month_member (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_month_id BIGINT NOT NULL,              -- hros_att_group_month
    employee_id    BIGINT NOT NULL,              -- hros_employee
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_group_month_member
    ON hros_att_group_month_member (group_month_id, employee_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_att_group_month_member_gm ON hros_att_group_month_member (group_month_id);
COMMENT ON TABLE hros_att_group_month_member IS '封账名单快照 (封账时刻在册成员定格; 解封不删, 重封重建)';

CREATE TABLE hros_sal_group_month (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id     BIGINT   NOT NULL,              -- hros_sal_group (薪资配置行 id, 同 hros_sal_monthly.group_id)
    stat_year    SMALLINT NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month   SMALLINT NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    last_calc_at TIMESTAMPTZ NOT NULL DEFAULT now(), -- 最近一次整批计算成功落库时间 (补建/手填不刷新)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_group_month
    ON hros_sal_group_month (group_id, stat_year, stat_month) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_group_month IS '考勤组×月计薪批记录 (方案 v2 第二刀; last_calc_at 只在整批计算成功落库时刷新)';

-- 历史回填: 全部既有月报行已过封账 (archive_status ≥ 2) 的 (组,月) 建已封账行
WITH pairs AS (
    SELECT am.group_id AS att_group_id, m.stat_year, m.stat_month,
           COUNT(*) AS total,
           COUNT(*) FILTER (WHERE m.archive_status >= 2) AS sealed_cnt,
           array_agg(m.employee_id ORDER BY m.employee_id) AS emps
      FROM hros_att_monthly m
      JOIN hros_att_group_member am ON am.employee_id = m.employee_id AND am.deleted = FALSE
      JOIN hros_att_group ag ON ag.id = am.group_id AND ag.deleted = FALSE
     WHERE m.deleted = FALSE
     GROUP BY am.group_id, m.stat_year, m.stat_month
)
INSERT INTO hros_att_group_month (group_id, stat_year, stat_month, sealed, sealed_at)
SELECT att_group_id, stat_year, stat_month, TRUE, now()
  FROM pairs
 WHERE total = sealed_cnt;

-- 快照: 已回填封账月的既有月报行员工
WITH pairs AS (
    SELECT am.group_id AS att_group_id, m.stat_year, m.stat_month,
           COUNT(*) AS total,
           COUNT(*) FILTER (WHERE m.archive_status >= 2) AS sealed_cnt,
           array_agg(m.employee_id ORDER BY m.employee_id) AS emps
      FROM hros_att_monthly m
      JOIN hros_att_group_member am ON am.employee_id = m.employee_id AND am.deleted = FALSE
      JOIN hros_att_group ag ON ag.id = am.group_id AND ag.deleted = FALSE
     WHERE m.deleted = FALSE
     GROUP BY am.group_id, m.stat_year, m.stat_month
)
INSERT INTO hros_att_group_month_member (group_month_id, employee_id)
SELECT gm.id, emp.employee_id
  FROM hros_att_group_month gm
  JOIN pairs p ON p.att_group_id = gm.group_id
              AND p.stat_year = gm.stat_year
              AND p.stat_month = gm.stat_month
              AND p.total = p.sealed_cnt
  CROSS JOIN LATERAL unnest(p.emps) AS emp(employee_id);

-- 部分人封过账的月份清单 (未建封账行, 交人事重新整组封账)
DO $$
DECLARE
    msg TEXT;
BEGIN
    WITH pairs AS (
        SELECT am.group_id AS att_group_id, m.stat_year, m.stat_month,
               COUNT(*) AS total,
               COUNT(*) FILTER (WHERE m.archive_status >= 2) AS sealed_cnt
          FROM hros_att_monthly m
          JOIN hros_att_group_member am ON am.employee_id = m.employee_id AND am.deleted = FALSE
          JOIN hros_att_group ag ON ag.id = am.group_id AND ag.deleted = FALSE
         WHERE m.deleted = FALSE
         GROUP BY am.group_id, m.stat_year, m.stat_month
    )
    SELECT string_agg(format('%s %s-%s (%s/%s 行已封)', ag.name, p.stat_year, p.stat_month, p.sealed_cnt, p.total), '; ')
      INTO msg
      FROM pairs p
      JOIN hros_att_group ag ON ag.id = p.att_group_id
     WHERE p.sealed_cnt > 0 AND p.sealed_cnt < p.total;
    IF msg IS NOT NULL THEN
        RAISE NOTICE '部分人封过账的月份 (按未封账处理, 需人事重新整组封账): %', msg;
    END IF;
END $$;

-- 每人封账态列停用 (保留列供历史留档; 新读写一律走 hros_att_group_month)
COMMENT ON COLUMN hros_att_monthly.archive_status IS 'V292 起停用: 封账态改由 hros_att_group_month 承载';
COMMENT ON COLUMN hros_att_monthly.archived_at IS 'V292 起停用: 财务落档下线';
COMMENT ON COLUMN hros_att_monthly.pay_settled_at IS 'V292 起仍用于调休折钱幂等标记 (封账流程写)';

-- 权限点 attendance.monthly.finance 库内退役 (财务落档端点下线)
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'attendance.monthly.finance');

DELETE FROM sys_menu WHERE perms IN ('attendance.monthly.finance');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' <> 'attendance.monthly.finance'), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' IS NOT NULL
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' @> '["attendance.monthly.finance"]'::jsonb;

-- 权限点 act:att.archive「月报财务审批落档」库内退役 (整组封账后财务落档动作下线; 保留其他 act:att.*)
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms = 'act:att.archive');

DELETE FROM sys_menu WHERE perms IN ('act:att.archive');

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE((SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points')
                     WITH ORDINALITY AS t(p, ord)
                    WHERE p #>> '{}' <> 'act:att.archive'), '[]'::jsonb))
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' IS NOT NULL
   AND jsonb_typeof(data->'points') = 'array'
   AND data->'points' @> '["act:att.archive"]'::jsonb;
-- =====================================================================
-- V144__hros_att_shift_calendar_card.sql — 考勤域刀1「基础模型」: 班次库 + 工作日历 + 卡方式
--   复刻范围定案 (grilling 2026-10-25, recon/specs/attendance.md + 企微参照流):
--   ① hros_att_shift 班次库: 多段上下班 (至多三段, 依序不重叠) + 休息段 (折减工时)
--      + 半天切分 (am_end/pm_start, 空=取休息段兜底) + 可打卡时段 (card_end ≤ card_start
--      = 次日语义, 企微「04:00 - 次日03:59」形态) + 迟到宽限 + 班次工时 (写侧折算落列)
--      + 内置「休息」班 (shift_type=2, 排班日不出勤语义, 刀4 排班消费);
--   ② hros_att_group 组升级: attendance_type (1固定/2排班真做, 100弹性/98不打卡
--      码位预留但引擎按固定班降级 — 偏离备案 attendance.md) + shift_id 挂班次
--      + 双周工作日 (biweekly + workdays2 下周位图; 本周边界锚 BIWEEKLY_EPOCH);
--      原 work_start/work_end/rest_start/rest_end 四列数据迁入派生班次后删除
--      (单一真源 = shift, 组只挂 id);
--   ③ hros_att_group_special_day 组级特殊日期 (1无需打卡/2需打卡, 优先级高于节假日);
--      ④ hros_holiday 全局法定节假日 (1休/2班), 演示种子仅休日不含调休班日
--      (班日由管理端维护, 非法定口径声明见种子注释);
--      ⑤ hros_att_card_point / hros_att_card_wifi 打卡地点/WiFi 台账 (企微 card_point/
--      card_wifi 结构取证: point 必填 name/address_name/card_range/longitude/latitude,
--      wifi 必填 ssid/mac); ⑥ hros_att_punch 扩 stage_no (班段 1~3) + source 值域
--      (1管理端补录/2门户自助/3地点/4WiFi) + card_point_id/card_wifi_id 引用列。
--   口径: 软删表唯一位 partial unique WHERE deleted = FALSE (对齐 V100~V117)。
-- =====================================================================

CREATE TABLE hros_att_shift (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,   -- 班次名 (未删行内唯一, 写侧 ATT-1045)
    shift_type    SMALLINT    NOT NULL DEFAULT 1 CHECK (shift_type IN (1, 2)),
                  -- 1工作班 / 2休息班 (内置「休息」行, 语义=当日不出勤)
    start_1       TIME        NOT NULL,    -- 一段上班时刻 (工作班必填)
    end_1         TIME        NOT NULL,
    start_2       TIME,                    -- 二段 (成对可空, 依序不重叠)
    end_2         TIME,
    start_3       TIME,                    -- 三段
    end_3         TIME,
    rest_start    TIME,                    -- 休息段 (落在一段内, 工时折减; 与 rest_end 成对)
    rest_end      TIME,
    am_end        TIME,                    -- 半天切分: 上午止 (空 = 取 rest_start 兜底)
    pm_start      TIME,                    -- 半天切分: 下午起 (空 = 取 rest_end 兜底)
    card_start    TIME        NOT NULL DEFAULT '04:00', -- 可打卡时段起
    card_end      TIME        NOT NULL DEFAULT '03:59', -- 可打卡时段止 (≤card_start = 次日语义)
    grace_minutes INT         NOT NULL DEFAULT 0 CHECK (grace_minutes BETWEEN 0 AND 120),
                  -- 迟到宽限分钟 (上班卡晚于 start_1 但落在宽限内不算迟到)
    work_hours    NUMERIC(4,1) NOT NULL DEFAULT 0 CHECK (work_hours >= 0),
                  -- 班次工时 (写侧折算 Σ段时长-休息; 展示/薪资读口用)
    color         VARCHAR(20),             -- 班次色 (前端展示)
    is_default    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (end_1 > start_1),
    CHECK ((start_2 IS NULL) = (end_2 IS NULL)),
    CHECK ((start_3 IS NULL) = (end_3 IS NULL)),
    CHECK (start_2 IS NULL OR start_2 >= end_1),
    CHECK (end_2 IS NULL OR end_2 > start_2),
    CHECK (start_3 IS NULL OR start_3 >= end_2),
    CHECK (end_3 IS NULL OR end_3 > start_3),
    CHECK ((rest_start IS NULL) = (rest_end IS NULL))
);
CREATE UNIQUE INDEX uk_hros_att_shift_name ON hros_att_shift (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_shift IS '班次库 (多段上下班+休息段+半天切分+可打卡时段+宽限, 软删)';

-- ② 考勤组升级: 挂班次 + 组类型 + 双周工作日 (先加列 → 数据迁移 → 删旧时刻列)
ALTER TABLE hros_att_group
    ADD COLUMN attendance_type SMALLINT NOT NULL DEFAULT 1
        CHECK (attendance_type IN (1, 2, 100, 98)),
        -- 1固定班/2排班班 (真做) / 100弹性/98不打卡 (码位预留, 引擎降级备案)
    ADD COLUMN shift_id BIGINT,            -- 挂接班次 (hros_att_shift; 写侧必填闸 ATT-1049)
    ADD COLUMN workdays2 SMALLINT CHECK (workdays2 BETWEEN 1 AND 127),
        -- 下周工作日位图 (bit0=周一..bit6=周日; biweekly=FALSE 时不消费)
    ADD COLUMN biweekly BOOLEAN NOT NULL DEFAULT FALSE;
        -- 双周模式 (TRUE = 本周按 workdays / 下周按 workdays2 交替, 周序锚 BIWEEKLY_EPOCH)

-- 数据迁移: 每个现存组派生一个同名班次 (旧单段班语义原样搬), 再挂接 shift_id
INSERT INTO hros_att_shift (name, shift_type, start_1, end_1, rest_start, rest_end, work_hours)
SELECT g.name || ' 班次', 1, g.work_start, g.work_end, g.rest_start, g.rest_end,
       ROUND((EXTRACT(EPOCH FROM (g.work_end - g.work_start))
             - COALESCE(EXTRACT(EPOCH FROM (g.rest_end - g.rest_start)), 0)) / 3600.0, 1)
  FROM hros_att_group g
 WHERE g.deleted = FALSE;

UPDATE hros_att_group g
   SET shift_id = s.id
  FROM hros_att_shift s
 WHERE s.name = g.name || ' 班次' AND s.deleted = FALSE AND g.deleted = FALSE;

ALTER TABLE hros_att_group
    DROP COLUMN work_start,
    DROP COLUMN work_end,
    DROP COLUMN rest_start,
    DROP COLUMN rest_end;

COMMENT ON COLUMN hros_att_group.attendance_type IS '组类型 1固定/2排班/100弹性/98不打卡 (100/98 引擎降级备案)';
COMMENT ON COLUMN hros_att_group.shift_id IS '挂接班次 (hros_att_shift.id)';
COMMENT ON COLUMN hros_att_group.workdays2 IS '下周工作日位图 (双周模式交替用)';

-- ③ 组级特殊日期 (优先级: 特殊日期 > 全局节假日 > 工作日位图)
CREATE TABLE hros_att_group_special_day (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id     BIGINT   NOT NULL,       -- hros_att_group
    special_date DATE     NOT NULL,
    day_type     SMALLINT NOT NULL CHECK (day_type IN (1, 2)),
                 -- 1无需打卡 (节假日式休) / 2需打卡 (调休上班式)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_special_day ON hros_att_group_special_day (group_id, special_date)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_group_special_day IS '考勤组特殊日期 (组级无需打卡/需打卡日, 软删)';

-- ④ 全局法定节假日 (年份维度由日期自带; 管理端按年维护)
CREATE TABLE hros_holiday (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    holiday_date DATE     NOT NULL,
    day_type     SMALLINT NOT NULL CHECK (day_type IN (1, 2)),
                 -- 1休 (非工作日) / 2班 (调休上班)
    name         VARCHAR(50),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_holiday_date ON hros_holiday (holiday_date) WHERE deleted = FALSE;
COMMENT ON TABLE hros_holiday IS '全局节假日 (1休/2班, 日结引擎统一引用, 软删)';

-- 演示种子: 2026 休日 (仅休、不含调休班日 —— 班日由管理端按官方口径自行维护, 非法定声明)
INSERT INTO hros_holiday (holiday_date, day_type, name) VALUES
    ('2026-01-01', 1, '元旦'),
    ('2026-01-02', 1, '元旦'),
    ('2026-02-16', 1, '春节'),
    ('2026-02-17', 1, '春节'),
    ('2026-02-18', 1, '春节'),
    ('2026-02-19', 1, '春节'),
    ('2026-02-20', 1, '春节'),
    ('2026-04-06', 1, '清明节'),
    ('2026-05-01', 1, '劳动节'),
    ('2026-06-19', 1, '端午节'),
    ('2026-09-25', 1, '中秋节'),
    ('2026-10-01', 1, '国庆节'),
    ('2026-10-02', 1, '国庆节'),
    ('2026-10-05', 1, '国庆节'),
    ('2026-10-06', 1, '国庆节'),
    ('2026-10-07', 1, '国庆节');

-- ⑤ 打卡地点 / WiFi 台账 (企微 card_point/card_wifi 必填链取证原样)
CREATE TABLE hros_att_card_point (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(100)  NOT NULL,  -- 地点名称 (未删行内唯一, ATT-1053)
    address_name VARCHAR(200)  NOT NULL,  -- 详细地址
    card_range_m INT           NOT NULL DEFAULT 100 CHECK (card_range_m >= 1),
                 -- 有效打卡范围 (米)
    longitude    NUMERIC(10,6) NOT NULL,
    latitude     NUMERIC(10,6) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_card_point_name ON hros_att_card_point (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_card_point IS '打卡地点台账 (名称/地址/范围米/经纬度, 软删)';

CREATE TABLE hros_att_card_wifi (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ssid       VARCHAR(64) NOT NULL,
    mac        VARCHAR(32) NOT NULL,       -- 同 ssid+mac 未删行内唯一 (ATT-1055)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_card_wifi_pair ON hros_att_card_wifi (ssid, mac) WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_card_wifi IS '打卡 WiFi 台账 (ssid+mac, 软删)';

-- ⑥ 打卡流水扩列: 班段 + 卡方式引用 + source 值域放宽
ALTER TABLE hros_att_punch
    ADD COLUMN stage_no SMALLINT NOT NULL DEFAULT 1 CHECK (stage_no BETWEEN 1 AND 3),
        -- 班段 (多段班第几段上下班; 单段班恒 1, 存量行迁移默认 1)
    ADD COLUMN card_point_id BIGINT,      -- 地点卡引用 (source=3)
    ADD COLUMN card_wifi_id  BIGINT;      -- WiFi 卡引用 (source=4)

ALTER TABLE hros_att_punch DROP CONSTRAINT hros_att_punch_source_check;
ALTER TABLE hros_att_punch
    ADD CONSTRAINT hros_att_punch_source_check CHECK (source IN (1, 2, 3, 4));
    -- 1管理端补录 / 2门户自助 / 3地点打卡 / 4WiFi打卡

COMMENT ON COLUMN hros_att_punch.stage_no IS '打卡班段 1~3 (多段班消费; 单段班恒 1)';

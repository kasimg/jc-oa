-- =====================================================================
-- V113__hros_attendance_monthly_balance_schema.sql — hros 复刻五期「考勤月汇总 + 假期余额」自研首刀
--   * hros_att_monthly      月汇总: 员工×自然月一行的**纯派生结果表**（不建新流水表）——
--                           数值全部由 hros_att_daily 二次聚合（重算引擎单源，幂等 upsert，
--                           风格对齐日结），加班次数经已批加班单（form_type=12 status=2）
--                           只读聚合。〔存储模型自研定案〕选落表而非查询时现算的理由：
--                           ① 原站月考勤为「台账」语义（general/emp_list month_account_state
--                           核算状态机），报表需要可锁定的结果行；② 分页/异常筛选走单表
--                           wrapper 即可（红线 D19），避免每次翻页全月重聚合；
--                           ③ 双层派生链 punch→daily→monthly 单向，无第三条写路径 = 无双写
--                           台账（daily 未重算则 monthly 相应缺行，重算顺序闸在注释与文档钉死）。
--                           无该月日结行时重算清行（对齐日结「非工作日清行」口径）。
--   * hros_leave_balance    假期余额「半派生」模型：只落**授予额度**（员工×假种×年度一行），
--                           已用/剩余不落表 —— 读端点现算派生自已批请假单（form_type=9
--                           status=2 日期差，整天粒度裁剪到自然年，跨年假单按归属年分段计数
--                           〔自研定案〕），避免请假审批双写余额台账。
--                           假种码值〔自研定案，码表参照 recon/specs/attendance.md §2.8 取证子集〕：
--                           1年假(带薪)/2调休假/3事假/4病假；婚丧产假等行业标准集未取证，后置。
--                           授予与消耗均为整天〔自研定案：请假单无半天粒度，DECIMAL 列不预埋〕。
--   已用跨假种归属〔自研定案〕：hros_approval_form 无「假种」列且本刀不改 approval 代码，
--   消耗按假种码升序 FIFO 抵扣（年假→调休→事假→病假），超出总额度末档扣成负剩余（显式超休）。
--   口径：逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」（对齐 V100/V102/V104/V108）。
-- =====================================================================

CREATE TABLE hros_att_monthly (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT  NOT NULL,               -- hros_employee
    stat_year       INT     NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month      SMALLINT NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    should_days     INT NOT NULL DEFAULT 0,         -- 应出勤 = 当月日结行数（仅工作日生成行，一期恒 should_attend）
    attend_days     INT NOT NULL DEFAULT 0,         -- 实出勤 = 状态 1/2/3/4 天数（有卡且非旷工非请假；单侧缺卡计出勤〔自研定案〕）
    late_count      INT NOT NULL DEFAULT 0,         -- 迟到次数 = status=2 天数（缺卡日携带的迟到分钟不计次，见重算引擎注释）
    late_minutes    INT NOT NULL DEFAULT 0,         -- 迟到分钟 = 仅 status=2 天求和（与次数同档对账）
    early_count     INT NOT NULL DEFAULT 0,         -- 早退次数 = status=3 天数
    early_minutes   INT NOT NULL DEFAULT 0,         -- 早退分钟 = 仅 status=3 天求和
    miss_card_count INT NOT NULL DEFAULT 0,         -- 缺卡次数 = status=4 天数
    absent_days     INT NOT NULL DEFAULT 0,         -- 旷工天数 = status=5 天数
    leave_days      INT NOT NULL DEFAULT 0,         -- 请假天数 = status=6 天数（已批假单整日冲抵档计数）
    overtime_count  INT NOT NULL DEFAULT 0,         -- 加班次数 = 已批加班单与本月的重叠条数（approval 只读派生）
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_monthly_emp_period ON hros_att_monthly (employee_id, stat_year, stat_month)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_att_monthly_period ON hros_att_monthly (stat_year, stat_month);
COMMENT ON TABLE hros_att_monthly IS '月汇总（员工×自然月，纯派生自 hros_att_daily + 已批加班单；重算幂等 upsert，软删）';

CREATE TABLE hros_leave_balance (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id   BIGINT  NOT NULL,                 -- hros_employee
    leave_type    SMALLINT NOT NULL CHECK (leave_type IN (1, 2, 3, 4)), -- 1年假/2调休假/3事假/4病假（AttendanceLeaveTypeEnum）
    stat_year     INT     NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100), -- 额度归属年度
    granted_days  INT     NOT NULL CHECK (granted_days BETWEEN 0 AND 366),  -- 授予天数（整天粒度〔自研定案〕）
    remark        VARCHAR(200),                     -- 备注（发放依据/调整原因留痕）
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_leave_balance_emp_type_year ON hros_leave_balance (employee_id, leave_type, stat_year)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_leave_balance_employee ON hros_leave_balance (employee_id, stat_year);
COMMENT ON TABLE hros_leave_balance IS '假期余额授予额度（员工×假种×年度；已用/剩余不落表，读端点派生自已批请假单〔半派生自研定案〕）';

-- =====================================================================
-- V188__task_schema.sql — 任务中心 (待办下发系统) 表
--   * task_main: 一人一行 (组下发 = 每人一份独立任务, 批号 batch_no 只做归批展示
--     与整批撤回, 不做父子行), 自记任务 = 发起人 = 目标人的普通行, 不另立表。
--     三持久态 1进行中 / 2已完成 / 3已撤回; 逾期与临期不落库 (查询现算)。
--   * task_reminder: 提醒规则即计划行 (一条 = 截止前/后 x 分钟|小时|天),
--     写侧按 due_at 展开 fire_at; 扫描器每分钟取 fire_at<=now 且 sent_at 为空的未删行,
--     sent_at 置位即幂等 (不设分布式锁); 任务终态/规则重算时未发行的行软删作废
--     (sent_at 只记「真发出去」, 不作假置位; 已发行的行留作详情历史, 不再扫)。
-- =====================================================================

CREATE TABLE task_main (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_no      VARCHAR(32)  NOT NULL,             -- 批号 TK-<epoch 毫秒> (同批共享)
    title         VARCHAR(60)  NOT NULL,             -- 任务标题
    description   VARCHAR(1000),                     -- 任务说明
    priority      SMALLINT     NOT NULL DEFAULT 1 CHECK (priority IN (1, 2, 3)),
                                                     -- 1普通 / 2重要 / 3紧急
    initiator_id  BIGINT       NOT NULL,             -- 发起人 sys_user.id (会话解析, 禁前端传)
    initiator_name VARCHAR(64) NOT NULL,             -- 发起人显示名快照 (列表零 join)
    assignee_id   BIGINT       NOT NULL,             -- 目标人 sys_user.id (一人一行)
    assignee_name VARCHAR(64)  NOT NULL,             -- 目标人显示名快照
    assignee_dept VARCHAR(128),                      -- 目标人部门名快照 (列表展示用, 可空)
    due_at        TIMESTAMPTZ,                       -- 期望完成时刻 (选填; 只填日期 = 当天 23:59)
    status        SMALLINT     NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3)),
                                                     -- 1进行中 / 2已完成 / 3已撤回
    completed_at  TIMESTAMPTZ,                       -- 完成时刻 (仅 status=2)
    complete_note VARCHAR(500),                      -- 完成备注 (目标人填, 完成后不可改)
    retracted_at  TIMESTAMPTZ,                       -- 撤回时刻 (仅 status=3)
    retract_reason VARCHAR(200),                     -- 撤回原因 (选填)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_task_main_assignee ON task_main (assignee_id, status) WHERE deleted = FALSE;
CREATE INDEX idx_task_main_initiator ON task_main (initiator_id, status) WHERE deleted = FALSE;
CREATE INDEX idx_task_main_batch ON task_main (batch_no) WHERE deleted = FALSE;
-- 未完成任务的截止时刻扫描 (临期/逾期计数与排序在域内现算, 索引服务排序与计数)
CREATE INDEX idx_task_main_due ON task_main (status, due_at) WHERE deleted = FALSE;
COMMENT ON TABLE task_main IS '任务单 (一人一行; 组下发 = 每人一份独立任务, batch_no 归批)';

CREATE TABLE task_reminder (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task_id      BIGINT   NOT NULL,                  -- task_main.id
    position     SMALLINT NOT NULL CHECK (position IN (1, 2)),
                                                     -- 1截止前 / 2截止后
    offset_value SMALLINT NOT NULL CHECK (offset_value BETWEEN 1 AND 9999),
    offset_unit  SMALLINT NOT NULL CHECK (offset_unit IN (1, 2, 3)),
                                                     -- 1分钟 / 2小时 / 3天
    fire_at      TIMESTAMPTZ NOT NULL,               -- 计划发出时刻 (写侧按 due_at 展开)
    sent_at      TIMESTAMPTZ,                        -- 实际发出时刻 (非空即不再扫; 未发即作废走软删)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_task_reminder_scan ON task_reminder (fire_at)
    WHERE sent_at IS NULL AND deleted = FALSE;
CREATE INDEX idx_task_reminder_task ON task_reminder (task_id) WHERE deleted = FALSE;
COMMENT ON TABLE task_reminder IS '任务提醒计划行 (规则即计划, fire_at 展开; sent_at 置位即幂等)';
COMMENT ON COLUMN task_reminder.offset_unit IS '提前/延后单位: 1 分钟 / 2 小时 / 3 天';
COMMENT ON COLUMN task_reminder.position IS '相对截止时刻的位置: 1 截止前 / 2 截止后';

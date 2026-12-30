-- =====================================================================
-- V273__demand_schema.sql — 需求管理域 (demand) 三表
--   * demand_main: 一条需求一行, 走 提交 → 受理 → 处理 → 验收 全周期留痕;
--     状态 0待受理 / 1处理中 / 2待验收 / 3已完成 / 4已驳回 / 5已取消 (六态, 终态锁定);
--     单号 XQ-YYYYMMDD-NNN 唯一 (同日并发取号撞唯一即重试, 上限后 DEMAND-1012);
--     提交人/受理人双列 + 显示名快照 (列表零 join), 受理人提交时必填指定、待受理期 admin 可改派;
--     四维验收评分 (响应速度/专业质量/沟通配合/整体满意度, 1~5 星) + 综合分 = 四维均值
--     (NUMERIC(2,1) 保留 1 位); 强制完成/无账号结单评价分为空, 均分只统计已评价单。
--     「逾期未验收」= 待验收超 7 天, 读侧现算不落库 (落库态多一条时间推导写路径)。
--   * demand_log: append-only 流水 (每次成功迁移恰一行; 动作 12 值见 CHECK),
--     admin 代操作 admin_override = TRUE。
--   * demand_comment: append-only 留言 (无编辑/删除; 内容 ≤1000 由服务端校验)。
--   * 附件本体 FileStore biz=demand (上传走 /api/file/upload, 读闸 = 域点 demand.use),
--     行内 attachments 只存元数据快照 [{id,name,size,type,path}] (照工作汇报 V203 形)。
-- =====================================================================

-- ---------- 1. 需求主表 ----------
CREATE TABLE demand_main (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                  VARCHAR(20)  NOT NULL,             -- 单号 XQ-YYYYMMDD-NNN (唯一)
    title                 VARCHAR(100) NOT NULL,             -- 标题 (≤100)
    description           TEXT         NOT NULL,             -- 描述正文 (≤2000 服务端校验)
    category              VARCHAR(32)  NOT NULL,             -- 分类 (字典 demandCat 的 dict_value)
    priority              SMALLINT     NOT NULL DEFAULT 2 CHECK (priority IN (1, 2, 3)),
                                                             -- 1高 / 2中 / 3低
    due_date              DATE,                              -- 期望完成日期 (可空; 按时率分母只计有值单)
    submitter_user_id     BIGINT       NOT NULL,             -- 提交人 sys_user.id (会话解析, 禁前端传)
    submitter_name        VARCHAR(64)  NOT NULL,             -- 提交人显示名快照
    handler_user_id       BIGINT       NOT NULL,             -- 受理人 sys_user.id (提交时必填指定)
    handler_name          VARCHAR(64)  NOT NULL,             -- 受理人显示名快照
    status                SMALLINT     NOT NULL DEFAULT 0 CHECK (status IN (0, 1, 2, 3, 4, 5)),
                                                             -- 0待受理 / 1处理中 / 2待验收 / 3已完成 / 4已驳回 / 5已取消
    submitted_at          TIMESTAMPTZ,                       -- 提交时刻 (建单即落)
    accepted_at           TIMESTAMPTZ,                       -- 受理时刻 (仅 0→1)
    finished_at           TIMESTAMPTZ,                       -- 完成时刻 (仅 1→2; 平均处理时长起点段的终点)
    verified_at           TIMESTAMPTZ,                       -- 验收时刻 (仅 2→3 验收通过, 强制完成为空)
    closed_at             TIMESTAMPTZ,                       -- 关闭时刻 (2→3 验收/强制完成, 平均生命周期终点)
    workload              SMALLINT     CHECK (workload IN (1, 2, 3)),
                                                             -- 工作量 1轻 / 2中 / 3重 (完成时必填)
    handle_note           TEXT,                              -- 处理说明 (完成时必填, ≤1000)
    accept_note           TEXT,                              -- 验收意见 (验收通过/强制完成可选, ≤1000)
    close_reason          TEXT,                              -- 驳回/撤回/退回/强制完成理由 (≤1000)
    rating_speed          SMALLINT     CHECK (rating_speed BETWEEN 1 AND 5),          -- 响应速度
    rating_professional   SMALLINT     CHECK (rating_professional BETWEEN 1 AND 5),   -- 专业质量
    rating_communication  SMALLINT     CHECK (rating_communication BETWEEN 1 AND 5),  -- 沟通配合
    rating_overall        SMALLINT     CHECK (rating_overall BETWEEN 1 AND 5),        -- 整体满意度
    rating_avg            NUMERIC(2,1) CHECK (rating_avg BETWEEN 1.0 AND 5.0),        -- 四维均值
    proxy                 BOOLEAN      NOT NULL DEFAULT FALSE, -- admin 代录标记 (提交人 = 指定员工)
    attachments           JSONB        NOT NULL DEFAULT '[]'::jsonb,
                                                             -- 元数据快照 [{id,name,size,type,path}] (≤5 个)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 软删占键坑 (V60 教训): 唯一索引带 WHERE NOT deleted, 历史行不挡新单号
CREATE UNIQUE INDEX uk_demand_main_code ON demand_main (code) WHERE deleted = FALSE;
CREATE INDEX idx_demand_main_status ON demand_main (status) WHERE deleted = FALSE;
CREATE INDEX idx_demand_main_submitter ON demand_main (submitter_user_id) WHERE deleted = FALSE;
CREATE INDEX idx_demand_main_handler ON demand_main (handler_user_id) WHERE deleted = FALSE;
CREATE INDEX idx_demand_main_submitted ON demand_main (submitted_at) WHERE deleted = FALSE;
COMMENT ON TABLE demand_main IS '需求单 (提交→受理→处理→验收全周期; 六态终态锁定, 评价只能验收通过时写一次)';

-- ---------- 2. 需求流水 (append-only: 只增不改, 不设 updated/deleted) ----------
CREATE TABLE demand_log (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    demand_id        BIGINT      NOT NULL,                   -- demand_main.id
    action           VARCHAR(32) NOT NULL CHECK (action IN ('submit', 'edit', 'accept', 'reject',
                                                            'cancel', 'finish', 'return', 'verify',
                                                            'force_finish', 'reassign', 'proxy_create', 'comment')),
                                                             -- DemandLogActionEnum 码 (12 值)
    from_status      SMALLINT,                               -- 迁移前状态 (提交/代录/留言为空)
    to_status        SMALLINT,                               -- 迁移后状态 (编辑/留言为空)
    operator_user_id BIGINT      NOT NULL,                   -- 操作人 sys_user.id
    operator_name    VARCHAR(64) NOT NULL,                   -- 操作人显示名快照
    admin_override   BOOLEAN     NOT NULL DEFAULT FALSE,     -- admin 代操作标记 (改派/强制完成/代录)
    note             TEXT,                                   -- 理由/说明 (可空, ≤1000)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_demand_log_demand ON demand_log (demand_id, id);
COMMENT ON TABLE demand_log IS '需求流水 (append-only; 每次成功迁移恰一行, 编辑/留言也留痕)';

-- ---------- 3. 需求留言 (append-only: 无编辑/删除) ----------
CREATE TABLE demand_comment (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    demand_id  BIGINT      NOT NULL,                         -- demand_main.id
    user_id    BIGINT      NOT NULL,                         -- 留言人 sys_user.id
    user_name  VARCHAR(64) NOT NULL,                         -- 留言人显示名快照
    content    TEXT        NOT NULL,                         -- 留言正文 (≤1000 服务端校验)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_demand_comment_demand ON demand_comment (demand_id, id);
COMMENT ON TABLE demand_comment IS '需求留言 (append-only; 提交人与受理人互见, 终态后禁留言)';
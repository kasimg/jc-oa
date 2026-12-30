-- =====================================================================
-- V260__sys_job.sql — 定时任务系统 (2026-11-14 定时任务刀)
--   依据 docs/任务计划-定时任务系统-1114.md §3.3。
--
--   * sys_job 任务定义 + sys_job_run 执行流水 (append-only 面)。
--   * 扫描器模式: 引擎每分钟扫 next_fire_time <= now() 且 enabled 的行;
--     配置改动下轮扫描天然生效, 零重注册。
--   * next_fire_time 初值 NULL = 引擎首轮只初始化 (算下一未来点不执行),
--     避免迁移/重启时存量任务被立刻补跑一轮。
--   * sys_job_run 留最近 100 条: 清理是保留期治理, 红线 18 append-only 点名例外
--     (见 server/.agents/rules/红线总纲.md 第 18 条登记行)。
--   * 5 行种子: 4 存量 @Scheduled cron 照原常量值 (行为守恒, 常量随本刀删除)
--     + op-log-cleanup 新增; 全部 enabled=TRUE (迁移即生效, 生产行为不变)。
-- =====================================================================

CREATE TABLE sys_job (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_key         VARCHAR(64)  NOT NULL,
    name            VARCHAR(100) NOT NULL,
    description     VARCHAR(500) NOT NULL DEFAULT '',
    cron            VARCHAR(64)  NOT NULL,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    params          JSONB        NOT NULL DEFAULT '{}'::jsonb,
    next_fire_time  TIMESTAMPTZ,
    last_fire_time  TIMESTAMPTZ,
    last_status     VARCHAR(16),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_job_key ON sys_job (job_key) WHERE deleted = FALSE;
CREATE INDEX idx_sys_job_due ON sys_job (next_fire_time) WHERE enabled = TRUE AND deleted = FALSE;
COMMENT ON TABLE sys_job IS '定时任务定义 (扫描器模式: next_fire_time <= now 且 enabled 即到期)';
COMMENT ON COLUMN sys_job.job_key IS '任务唯一键 = JobHandler.key(), 启动时校验注册表一一对应';
COMMENT ON COLUMN sys_job.cron IS 'Spring CronExpression 6 位含秒';
COMMENT ON COLUMN sys_job.params IS '任务参数 jsonb, 形状由各 JobHandler 自己的 record 定义';
COMMENT ON COLUMN sys_job.next_fire_time IS '下次触发时刻 (NULL = 待引擎首轮初始化, 不执行)';
COMMENT ON COLUMN sys_job.last_status IS '上次执行结果: success/fail/skipped/missed (仅供列表展示)';

CREATE TABLE sys_job_run (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id       BIGINT      NOT NULL REFERENCES sys_job (id),
    trigger_type VARCHAR(16) NOT NULL,
    status       VARCHAR(16) NOT NULL,
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    duration_ms  INT         NOT NULL DEFAULT 0,
    error_brief  VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_job_run_job ON sys_job_run (job_id, id DESC);
COMMENT ON TABLE sys_job_run IS '定时任务执行流水 (append-only; 每任务留最近 100 条, 保留期治理点名例外)';
COMMENT ON COLUMN sys_job_run.trigger_type IS 'schedule 定时 / manual 手动';
COMMENT ON COLUMN sys_job_run.status IS 'success / fail / skipped / missed';
COMMENT ON COLUMN sys_job_run.error_brief IS '失败摘要 (截断 500), 完整栈走日志';

INSERT INTO sys_job (job_key, name, description, cron, params) VALUES
    ('leave-auto-grant', '假期自动发放', '每年 1 月 1 日按方案配置自动发放当年假期额度', '0 40 0 1 1 *', '{}'::jsonb),
    ('personnel-flow-sweep', '人事流程清扫', '离职日到点自动转出 + 回收站超期清理', '0 10 2 * * *', '{}'::jsonb),
    ('task-reminder', '任务提醒', '每分钟扫一轮到期计划行并推送提醒', '0 * * * * *', '{}'::jsonb),
    ('report-reminder', '报表催报', '到点催报 (周期起点读 sys_config report.period_start)', '0 * * * * *', '{}'::jsonb),
    ('op-log-cleanup', '操作日志清理', '删除 sys_op_log 中超保留期的行', '0 30 3 * * *', '{"retainDays":180}'::jsonb);

-- 权限点 act:sysadmin.job (载体树点, 挂 page:sysadmin) + 授 admin 角色;
-- 写闸 can 形 sysadmin.job 在 SysadminConstants.JOB_MANAGE_POINT, 与 seed auth.sql 同批双写
-- (V235/V255 先例: 种子只对 reset-dev 生效, 生产/测试库 Flyway-only, 故本迁移是唯一真源)。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '定时任务管理', 2, 'act:sysadmin.job', 195, 1, 0 FROM sys_menu p
 WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:sysadmin.job');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms = 'act:sysadmin.job'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

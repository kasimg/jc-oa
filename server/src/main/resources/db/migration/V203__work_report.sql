-- =====================================================================
-- V203__work_report.sql — 员工工作汇报 (工作日报) 表 + 周期配置种子 + 消息模板 + 菜单权限树
--   * 纯台账无审批 (grilling 2026-11-03 拍板): 月度绩效统计是硬需求, 审批单模型无
--     「人×周期」唯一键与跨人聚合端点, 独立建表; 与项目日报 daily_report (V25) 无关。
--   * work_report: 一人一周期一行, 只能提交当前开放周期 (周期 = 当日 <起点> – 次日 <起点>,
--     边界走 sys_config report.period_start, 默认 09:30); 同周期重复提交 = 覆盖更新,
--     旧版进 work_report_log 留痕 (照 daily_report_log 形)。
--   * work_report_receiver_cfg: 记住上次汇报对象 (提交时默认带出; sysadmin 代改走管理端)。
--   * work_report_remind: 每日提醒台账 (扫描器每分钟扫, 认领置位即幂等, 照 task_reminder 形)。
--   * receivers 快照 [{id,name}]: 列表零 join; 收到箱 = @> 包含查询 (GIN jsonb_path_ops)。
--   * 附件本体 FileStore biz=report (上传走 /api/file/upload-report 登录口, 照 approval 先例),
--     行内只存元数据快照。
-- =====================================================================

-- ---------- 1. 表 ----------
CREATE TABLE work_report (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reporter_user_id BIGINT      NOT NULL,             -- 提交人 sys_user.id (会话解析, 禁前端传)
    reporter_name    VARCHAR(64) NOT NULL,             -- 提交人显示名快照 (列表零 join)
    period_date      DATE        NOT NULL,             -- 周期归属开始日 (周期 = 当日 <起点> – 次日 <起点>)
    content          JSONB       NOT NULL DEFAULT '{}'::jsonb,
                                                       -- {"today":必填,"plan":"","others":""} 固定三键
    attachments      JSONB       NOT NULL DEFAULT '[]'::jsonb,
                                                       -- 元数据快照 [{id,name,size,type,at,by,path}] (V170 形)
    receivers        JSONB       NOT NULL DEFAULT '[]'::jsonb,
                                                       -- 汇报对象快照 [{id,name}]
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 软删占键坑 (V60 教训): 唯一索引带 NULLS NOT DISTINCT + WHERE NOT deleted
CREATE UNIQUE INDEX uk_work_report_period ON work_report (reporter_user_id, period_date)
    NULLS NOT DISTINCT WHERE deleted = FALSE;
CREATE INDEX idx_work_report_reporter ON work_report (reporter_user_id, period_date DESC)
    WHERE deleted = FALSE;
CREATE INDEX idx_work_report_receivers ON work_report USING gin (receivers jsonb_path_ops)
    WHERE deleted = FALSE;
COMMENT ON TABLE work_report IS '员工工作汇报 (一人一周期一行; 重复提交=覆盖, 只能交当前开放周期)';

CREATE TABLE work_report_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id     BIGINT      NOT NULL,                -- work_report.id
    action        VARCHAR(20) NOT NULL CHECK (action IN ('首交', '覆盖')),
                                                       -- WorkReportLogAction 码即文案 (daily_report_log 同族)
    detail        VARCHAR(200),                        -- 留痕说明 (可空)
    operator_name VARCHAR(64) NOT NULL,                -- 操作人显示名快照
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_work_report_log_report ON work_report_log (report_id);
COMMENT ON TABLE work_report_log IS '工作汇报留痕 (append-only; 首交/覆盖历史可追溯, 禁 UPDATE/DELETE)';

CREATE TABLE work_report_receiver_cfg (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT NOT NULL,                     -- 属主 sys_user.id (一人一行)
    receivers     JSONB   NOT NULL DEFAULT '[]'::jsonb,-- 记住的默认汇报对象 [{id,name}]
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_work_report_receiver_cfg_user ON work_report_receiver_cfg (user_id)
    NULLS NOT DISTINCT WHERE deleted = FALSE;
COMMENT ON TABLE work_report_receiver_cfg IS '工作汇报默认汇报对象 (提交时记住, 第二次默认带出)';

CREATE TABLE work_report_remind (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    period_date DATE NOT NULL,                         -- 周期归属开始日 (一天一提醒)
    user_id     BIGINT NOT NULL,                       -- 未交者 sys_user.id
    sent_at     TIMESTAMPTZ,                           -- 实际发出时刻 (非空即不再扫; 认领幂等)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_work_report_remind_scan ON work_report_remind (period_date)
    WHERE sent_at IS NULL AND deleted = FALSE;
CREATE UNIQUE INDEX uk_work_report_remind ON work_report_remind (period_date, user_id)
    NULLS NOT DISTINCT WHERE deleted = FALSE;
COMMENT ON TABLE work_report_remind IS '工作汇报每日提醒台账 (当期未交者一人一行, 行留作历史)';

-- ---------- 2. 周期边界配置种子 (sys_config; 改值 = 管理员改库, 本刀不做配置端点) ----------
INSERT INTO sys_config (config_name, config_key, config_value, is_system)
SELECT '工作汇报周期起点', 'report.period_start', '09:30', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'report.period_start');

-- ---------- 3. 两模板 (照 V189 形) ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('report_remind', '工作汇报填写提醒', '工作汇报填写提醒',
     '{periodText} 的工作汇报还没提交，请及时填写。',
     '工作汇报填写提醒',
     '{periodText} 的工作汇报还没提交，请及时填写。',
     '["periodText"]', '变量契约: 每日周期开始提醒未交者'),
    ('report_submitted', '收到工作汇报', '收到工作汇报：{reporterName}',
     '{reporterName} 提交了 {periodText} 的工作汇报。',
     '收到工作汇报：{reporterName}',
     '{reporterName} 提交了 {periodText} 的工作汇报。',
     '["reporterName","periodText"]', '变量契约: 提交通知汇报对象 (重复提交每次都通知, 交了什么去站内看)');

-- ---------- 4. 路由 (提醒 site+push; 提交通知仅 site —— app 本刀只有填报页, 无收到箱) ----------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('report_remind', 'RECEIVERS', NULL, 'site', '/reports', TRUE, '填写提醒 → 未交者 (站内信直达填报页)'),
    ('report_remind', 'RECEIVERS', NULL, 'push', '/pages/work-report-form/work-report-form', TRUE, '填写提醒 → app 填报页'),
    ('report_submitted', 'RECEIVERS', NULL, 'site', '/reports', TRUE, '提交通知 → 汇报对象 (站内信)');

-- ---------- 5. 菜单权限树 (免 id, 挂主业务 grp:G1 id=1000; 照 V189 形) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '工作汇报', 1, 'reports', 'workreport/index', 'menu:workreport', 'edit', 120, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:workreport');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '工作汇报页', 1, NULL, NULL, 'page:report', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:workreport'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:workreport');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '查看全员统计', 2, NULL, NULL, 'act:report.manage', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:workreport'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:report.manage');

-- admin 若依 perms 轨追加三行; 业务角色零预授权 (act 点在权限页发放)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:workreport', 'page:workreport', 'act:report.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 6. 载体点集 (幂等追加; 生产 Flyway-only 无载体行时命中 0 行 no-op) ----------
-- 6a) 全部非供应商角色: menu:workreport/page:workreport —— 填报对全体在职账号开放, 不设权限点
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:workreport", "page:workreport"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:workreport"]'::jsonb;

-- 6b) admin: act:report.manage (默认只有管理员能看全员统计, 别的角色在权限页逐人/逐角色发放)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:report.manage"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:report.manage"]'::jsonb;

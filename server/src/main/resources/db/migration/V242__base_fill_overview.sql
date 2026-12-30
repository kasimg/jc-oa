-- =====================================================================
-- V242__base_fill_overview.sql — 填报总览 + 月结工作台 (刀 A-1 server 面):
--   * 任务量留痕 (定案 15): 新 base_task_daily_log (append-only, AppendOnly 三列),
--     日报「删除重插」覆盖语义下值变即落痕、不抵消 —— 改回原值 = 两条记录如实保留,
--     来回痕迹即审计价值; 操作人区分自改/代改 (self_flag) + 姓名快照。
--     消费端 = 填报总览「修改次数」列 (天然可数) 与格子 ▲历史浮层。
--   * 任务加列 est_qty (定案 20①): 下发四要素 = 项目×基地×计价组合×预估量,
--     est_qty 可空仅参考 —— 不设总量上限、不参与计算与闸, 展示「预估 X/已报 Y」;
--     保底量不随下发 (floor_qty 列保留, 下发后由任务负责人后设, 见 act:basetask.member 的
--     floor-qty 端点), 既有任务 floor_qty 数据不动。
--   * 点结通知模板 (定案 20④): base_settle 模板 + site 路由, 点结/重结成功后
--     站内信通知组内成员 (当月合计/超量 + 异议找负责人; 重结 = 通知重发)。
--     受众 RECEIVERS: 收件人由点结现算 = 当月在册成员绑定账号, 不走角色/权限点解析。
-- =====================================================================

-- ---------- 1. base_task 加预估量 (可空, 仅参考) ----------
ALTER TABLE base_task ADD COLUMN est_qty NUMERIC(14,2);
COMMENT ON COLUMN base_task.est_qty IS '预估量 (可空, 仅参考: 不设总量上限、不参与计算与闸, 展示「预估 X/已报 Y」偏差)';

-- ---------- 2. 任务量留痕表 (append-only; AppendOnly 三列; 定案 15) ----------
CREATE TABLE base_task_daily_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by    BIGINT,
    created_at    TIMESTAMP,
    task_id       BIGINT NOT NULL,
    emp_id        BIGINT NOT NULL,
    emp_name      VARCHAR(50),                  -- 员工姓名快照
    report_date   DATE NOT NULL,
    old_qty       NUMERIC(14,2),                -- 首次填报 = NULL → 新值
    new_qty       NUMERIC(14,2) NOT NULL,
    self_flag     BOOLEAN NOT NULL,             -- true 自填 / false 负责人代改
    operator_name VARCHAR(50) NOT NULL          -- 操作人姓名快照
);
CREATE INDEX idx_base_task_daily_log
    ON base_task_daily_log (task_id, emp_id, report_date, created_at DESC);
COMMENT ON TABLE base_task_daily_log IS '任务量留痕 (append-only, 永不 UPDATE/DELETE): 日报值变即落痕不抵消, 改回原值也是两条记录; 修改次数 = 本表计数';

-- ---------- 3. 点结通知模板 + 路由 (变量契约与 BaseNotifyTemplateSource 一一对应) ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('base_settle', '任务量点结', '任务量已定稿：{taskTitle}（{ym}）',
     '「{taskTitle}」{ym} 月度任务量已点结：当月合计 {totalQty}，超量 {overQty}。如对数量有异议，请尽快与任务负责人沟通，当月核实后可重结。',
     '任务量已定稿：{taskTitle}（{ym}）',
     '「{taskTitle}」{ym} 月度任务量已点结：当月合计 {totalQty}，超量 {overQty}。如对数量有异议，请尽快与任务负责人沟通，当月核实后可重结。',
     '["taskTitle","ym","totalQty","overQty"]',
     '变量契约: 基地任务量结 (点结/重结成功后发; totalQty/overQty = 任务当月全员合计与超量合计; 收件人 = 当月在册成员绑定账号)');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('base_settle', 'RECEIVERS', NULL, 'site', '/base-task/{taskId}', TRUE, '任务量点结 → 组内成员 (站内信直达任务详情)');

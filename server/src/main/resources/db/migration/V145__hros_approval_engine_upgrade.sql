-- =====================================================================
-- V145__hros_approval_engine_upgrade.sql — 审批引擎升级 (考勤刀2, 企微参照流定案):
--   ① 条件路由表 hros_approval_route: 每 form_type 多条规则 (priority 小者先匹配,
--      未命中走默认分支, 再无 → 申请人自选链兜底); 条件三族 AND 组合 —— 申请部门 /
--      时长阈值(小时, 企微算子 大于/大于等于/等于/小于/小于等于/介于) / 假种多选;
--      节点链 nodes JSONB [{kind:approver|cc, mode:sequence|any|all,
--      source:members|dept_leader|applicant_choice, userIds:[..]}]。
--   ② hros_approval_form 扩列: cc_user_ids (抄送人快照, 路由 cc 节点 ∪ 申请人自选) /
--     ext JSONB (类型扩展: 补卡 workDate/punchType/stageNo/punchedAt, 出差·外出 place) /
--     duration_hours (时长小时, 路由条件与回写共用口径; 补卡/调班 NULL) /
--     route_id (命中路由留痕, NULL = 自选链兜底) / current_seq (节点序指针 ——
--     或签/会签同 seq 多人, 单值 approver 指针失效, 新指针以 seq 为准;
--     current_step_id/current_approver_user_id 保留双写, 依次节点旧查询兼容);
--     form_type CHECK 扩 (11出差/13补卡/30调班/32销假, 码位对齐原站 type_list)。
--   ③ hros_approval_step 扩列: sign_mode (1依次/2或签/3会签, 默认1) /
--     node_kind (1审批/2抄送 —— 抄送物化为留痕行, 不参与动作, 推进时跨过并通知);
--     uk (form_id, seq) 放宽为 (form_id, seq, approver_user_id) 容或签/会签同 seq 多行。
--   ④ 演示路由种子: 请假 >48h = 部门负责人+admin 会签; 请假默认 = 部门负责人依次。
--      (人事四型不配路由 —— 路由未命中且有默认规则才覆盖; 无规则型沿用申请人自选链,
--      PersonnelApprovalWriter 显式链行为不变。)
-- =====================================================================

CREATE TABLE hros_approval_route (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_type       SMALLINT      NOT NULL,   -- 审批类型 (对齐 hros_approval_form.form_type)
    name            VARCHAR(100)  NOT NULL,   -- 规则名 (同型未删行内唯一, APR-1080)
    priority        INT           NOT NULL DEFAULT 100 CHECK (priority BETWEEN 1 AND 999),
                  -- 优先级 (小者先匹配; 同型未删行内唯一, 默认分支除外)
    dept_ids        JSONB         NOT NULL DEFAULT '[]'::jsonb,
                  -- 条件: 申请部门 (hros_department id 数组, 空 = 不限)
    duration_op     SMALLINT      CHECK (duration_op IN (1, 2, 3, 4, 5, 6)),
                  -- 条件: 时长算子 1> 2>= 3= 4< 5<= 6介于 (空 = 不限)
    duration_hours  DECIMAL(7,1),             -- 算子比较值 (介于 = 下界)
    duration_hours2 DECIMAL(7,1),             -- 介于上界 (仅 op=6 消费)
    leave_types     JSONB         NOT NULL DEFAULT '[]'::jsonb,
                  -- 条件: 假种多选 (请假单, 空 = 不限)
    nodes           JSONB         NOT NULL,   -- 节点链 (形状见文件头; 非数组拒收 APR-1084)
    is_default      BOOLEAN       NOT NULL DEFAULT FALSE,
                  -- 默认分支 (未命中任何条件规则时走; 每型至多一条)
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_approval_route_name
    ON hros_approval_route (form_type, name) WHERE deleted = FALSE;
-- 同型优先级唯一 (默认分支不受此限 —— 默认分支不参与优先级匹配)
CREATE UNIQUE INDEX uk_hros_approval_route_priority
    ON hros_approval_route (form_type, priority) WHERE deleted = FALSE AND is_default = FALSE;
-- 每型至多一条默认分支
CREATE UNIQUE INDEX uk_hros_approval_route_default
    ON hros_approval_route (form_type) WHERE deleted = FALSE AND is_default = TRUE;
COMMENT ON TABLE hros_approval_route IS '审批条件路由 (企微条件分支的非画布形态: 条件→节点链, 软删)';

-- ② 单据扩列
ALTER TABLE hros_approval_form
    ADD COLUMN cc_user_ids   JSONB        NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN ext           JSONB,
    ADD COLUMN duration_hours DECIMAL(7,1),
    ADD COLUMN route_id      BIGINT,
    ADD COLUMN current_seq   SMALLINT;

ALTER TABLE hros_approval_form DROP CONSTRAINT hros_approval_form_form_type_check;
ALTER TABLE hros_approval_form
    ADD CONSTRAINT hros_approval_form_form_type_check
        CHECK (form_type IN (1, 2, 3, 4, 9, 10, 11, 12, 13, 30, 32));
        -- 11出差 / 13补卡 / 30调班 / 32销假 (码位对齐原站 type_list, recon/specs/approval.md §2.8)

COMMENT ON COLUMN hros_approval_form.cc_user_ids IS '抄送人 sys_user id 快照 (路由 cc 节点 ∪ 申请人自选)';
COMMENT ON COLUMN hros_approval_form.ext IS '类型扩展字段 JSON (补卡: workDate/punchType/stageNo/punchedAt; 出差·外出: place)';
COMMENT ON COLUMN hros_approval_form.duration_hours IS '时长 (小时, apply 时按班次工时口径折算; 补卡/调班 NULL)';
COMMENT ON COLUMN hros_approval_form.route_id IS '命中路由规则 id (NULL = 无路由, 申请人自选链兜底)';
COMMENT ON COLUMN hros_approval_form.current_seq IS '当前节点序 (或签/会签多人节点指针; 终态 NULL)';

-- ③ 步骤扩列 + uk 放宽
ALTER TABLE hros_approval_step
    ADD COLUMN sign_mode SMALLINT NOT NULL DEFAULT 1 CHECK (sign_mode IN (1, 2, 3)),
                  -- 1依次 (每人一行 seq 递增) / 2或签 (同 seq 任一人同意即过) / 3会签 (同 seq 全员同意)
    ADD COLUMN node_kind SMALLINT NOT NULL DEFAULT 1 CHECK (node_kind IN (1, 2));
                  -- 1审批 / 2抄送留痕 (不参与动作)

DROP INDEX IF EXISTS uk_hros_approval_step_seq;
CREATE UNIQUE INDEX uk_hros_approval_step_node
    ON hros_approval_step (form_id, seq, approver_user_id) WHERE deleted = FALSE;

COMMENT ON COLUMN hros_approval_step.sign_mode IS '节点多人审批方式 1依次/2或签/3会签';
COMMENT ON COLUMN hros_approval_step.node_kind IS '节点种类 1审批/2抄送留痕';

-- 待办谓词升级配套索引 (节点式待办: 当前 seq 的审批行)
CREATE INDEX idx_hros_approval_step_form_seq
    ON hros_approval_step (form_id, seq) WHERE deleted = FALSE AND node_kind = 1;

-- 补卡审批回写补打卡流水: 打卡来源扩 5=补卡审批 (AttendancePunchSourceEnum 对齐)
ALTER TABLE hros_att_punch DROP CONSTRAINT hros_att_punch_source_check;
ALTER TABLE hros_att_punch
    ADD CONSTRAINT hros_att_punch_source_check CHECK (source IN (1, 2, 3, 4, 5));

-- ④ 演示路由种子 (请假两档; 审批人用 seed 账号桥接, admin=1)
INSERT INTO hros_approval_route
    (form_type, name, priority, dept_ids, duration_op, duration_hours, leave_types, nodes,
     is_default, enabled)
VALUES
    (9, '请假超48小时-负责人与主管会签', 10, '[]',
     1, 48.0, '[]',
     '[{"kind":"approver","mode":"all","source":"dept_leader","userIds":[]},
       {"kind":"approver","mode":"all","source":"members","userIds":[1]}]'::jsonb,
     FALSE, TRUE),
    (9, '请假默认-部门负责人', 999, '[]', NULL, NULL, '[]',
     '[{"kind":"approver","mode":"sequence","source":"dept_leader","userIds":[]}]'::jsonb,
     TRUE, TRUE);

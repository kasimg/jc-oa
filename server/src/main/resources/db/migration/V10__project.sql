-- =====================================================================
-- V10__project.sql — 项目核心面 (add-project-core T1.1, BR-PRO-4/7/8/9/12/13/14/15 + BR-TAG-1)
--   * prj_project 主档 (编号按日序生成只读 BR-PRO-15; 命名警告检测 BR-PRO-9 服务层;
--     验收环节多选有序 BR-PRO-12 = 字典 acceptance_stage 值数组; 项目标签多选 BR-TAG-1
--     = 字典 tag_project 值数组 (V5 已建类型); 要求准确率 BR-PRO-13 仅商务可维护)
--   * prj_status_log 状态留痕 append-only (BR-PRO-4/14; 终止备注全文)
--   * 状态机 7 态: 0 试标中 1 执行中 2 已验收 3 已对账 4 已开票 5 已收款 6 已终止
--     (推进角色矩阵 §2.2: 0→1/→6 商务(总监); 1→6 商务(总监); 1→2 PM;
--      2→3 商务; 3→4 商务(总监)/财务; 4→5 财务 — service 层校验, DB 只 CHECK 值域)
--   * 菜单 210~214; 字典: 验收环节 (空类型, 选项由字典管理维护)
--   划界: 项目成员/数据范围 blocked(整合版字段矩阵未述项目负责人字段, 待澄清);
--         计价/日报/交接/催办/看板见 add-project-core proposal 划界
-- =====================================================================

CREATE TABLE prj_project (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code               VARCHAR(50)   NOT NULL,     -- project-yyyyMMdd-N (BR-PRO-15 系统生成只读)
    name               VARCHAR(200)  NOT NULL,     -- 项目名称 (BR-PRO-9 不得体现客户信息, 警告不阻断)
    start_on           DATE          NOT NULL,     -- 开始时间 (默认当天可修改)
    end_on             DATE,                       -- 结束时间 (完结后补录, 非必填)
    acceptance_stages  JSONB         NOT NULL DEFAULT '[]',  -- 验收环节 (字典值有序数组 BR-PRO-12)
    tags               JSONB         NOT NULL DEFAULT '[]',  -- 项目标签 (字典 tag_project 值数组 BR-TAG-1)
    accuracy           NUMERIC(5,2),               -- 要求准确率 (BR-PRO-13 仅商务可维护)
    status             SMALLINT      NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_prj_project_code UNIQUE (code),
    CONSTRAINT ck_prj_project_status CHECK (status IN (0, 1, 2, 3, 4, 5, 6))
);
COMMENT ON TABLE prj_project IS '项目主档 (§2.2: 创建=商务; 状态机见 prj_status_log; 无删除口, 已终止=终态)';
COMMENT ON COLUMN prj_project.status IS '0 试标中 1 执行中 2 已验收 3 已对账 4 已开票 5 已收款 6 已终止';

CREATE TABLE prj_status_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id  BIGINT       NOT NULL,
    old_status  SMALLINT,
    new_status  SMALLINT     NOT NULL,
    reason      VARCHAR(500),                        -- 终止原因 (BR-PRO-14 终止必填, 全文留痕)
    created_by  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_prj_status_log ON prj_status_log (project_id, created_at DESC);
COMMENT ON TABLE prj_status_log IS '项目状态留痕 (BR-PRO-4 每次变更一条; BR-PRO-14 终止备注全文; append-only 无更新无删除)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 项目管理 (§2.2 矩阵: 创建/编辑=商务; 列表=商务/PM/财务/两总监+管理员;
-- 状态推进=按流转角色 service 校验; 准确率=商务)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (210, 0,   '项目管理', 1, '/project', 'project/index', 'project:list',    40, 0, 0),
    (211, 210, '新增项目', 2, NULL, NULL, 'project:create',  10, 0, 0),
    (212, 210, '编辑项目', 2, NULL, NULL, 'project:update',  20, 0, 0),
    (213, 210, '状态推进', 2, NULL, NULL, 'project:status',  30, 0, 0),
    (214, 210, '维护准确率', 2, NULL, NULL, 'project:accuracy', 40, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    -- 管理员
    (1, 210), (1, 211), (1, 212), (1, 213), (1, 214),
    -- 商务
    (2, 210), (2, 211), (2, 212), (2, 213), (2, 214),
    -- PM (列表只读 + 推进执行中→已验收)
    (3, 210), (3, 213),
    -- 财务 (列表 + 对账→开票→收款推进)
    (5, 210), (5, 213),
    -- 项目总监 (列表全局视角)
    (6, 210),
    -- 商务总监
    (7, 210), (7, 211), (7, 212), (7, 213);

-- ---------------------------------------------------------------------
-- 字典种子: 验收环节 (BR-PRO-12 数据源; 选项由字典管理维护, 整合版未枚举不编造)
-- 项目标签类型 tag_project 已随 V5 建立 (BR-TAG-1), 此处不重复
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('验收环节', 'acceptance_stage', 0, 'BR-PRO-12: 项目验收环节数据源 (多选有序, 选项由字典管理维护)');

-- =====================================================================
-- V1__baseline.sql — sys_* 基线 (P0-T5)
-- 依据: 自研开发计划 §2.5 (sys_user/role/menu/dept/user_role/role_menu/
--       role_dept/dict_*/config/oper_log/login_log/notice, 若依式设计清单)
-- 重写为 PG 惯例 (工程细化 §1.3/§1.4):
--   * 主键 BIGINT GENERATED ALWAYS AS IDENTITY (禁雪花)
--   * 时间 timestamptz; 枚举 smallint; 逻辑删 deleted boolean
--   * 逻辑删表唯一约束用 partial unique (WHERE NOT deleted), 物理唯一不受删行挤占
--   * 审计流水 (oper_log/login_log) append-only: 无 updated_*/deleted
--   * 不建物理外键 (对齐参照设计; 一致性由应用层 + 约束兜底)
-- 种子数据禁入本脚本 (工程细化 §11.4: 结构性种子 V2 起, 测试种子只进夹具)
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. sys_dept 部门树
-- ---------------------------------------------------------------------
CREATE TABLE sys_dept (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id   BIGINT        NOT NULL DEFAULT 0,
    ancestors   VARCHAR(500)  NOT NULL DEFAULT '',      -- 祖级路径 "0,1,3"
    name        VARCHAR(50)   NOT NULL,
    order_num   INT           NOT NULL DEFAULT 0,
    leader      VARCHAR(50),
    phone       VARCHAR(20),
    email       VARCHAR(100),
    status      SMALLINT      NOT NULL DEFAULT 0,       -- 0正常 1停用
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE sys_dept IS '部门树 (数据范围计算载体)';

-- ---------------------------------------------------------------------
-- 2. sys_user 用户
-- ---------------------------------------------------------------------
CREATE TABLE sys_user (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dept_id              BIGINT,
    username             VARCHAR(30)  NOT NULL,
    nickname             VARCHAR(50)  NOT NULL,
    user_type            SMALLINT     NOT NULL DEFAULT 0,   -- 0内部 1供应商 (SUP 自助, P2 细化)
    email                VARCHAR(100),
    phone                VARCHAR(20),
    gender               SMALLINT     NOT NULL DEFAULT 0,   -- 0未知 1男 2女
    avatar               TEXT,
    password             VARCHAR(100) NOT NULL,             -- BCrypt strength 10 (§11.5)
    status               SMALLINT     NOT NULL DEFAULT 0,   -- 0正常 1停用
    must_change_password BOOLEAN      NOT NULL DEFAULT FALSE, -- 首登强制改密 (§11.4)
    pwd_wrong_count      INT          NOT NULL DEFAULT 0,   -- 登录防爆破 DB 计数 (§11.5)
    locked_until         TIMESTAMPTZ,                       -- 失败 5 次锁 15min
    valid_until          TIMESTAMPTZ,                       -- 账号有效期 (供应商过期停登录, SUP 条款)
    login_ip             VARCHAR(128),
    login_at             TIMESTAMPTZ,
    remark               VARCHAR(500),
    created_by           BIGINT,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by           BIGINT,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted              BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_user_username ON sys_user (username) WHERE NOT deleted;
CREATE INDEX idx_sys_user_dept ON sys_user (dept_id);
COMMENT ON TABLE sys_user IS '用户 (管理员账号不进种子迁移, 首启日志打一次性密码 §11.4)';
COMMENT ON COLUMN sys_user.pwd_wrong_count IS '连续失败计数, 成功登录清零; >=5 置 locked_until=now()+15min';

-- ---------------------------------------------------------------------
-- 3. sys_role 角色
-- ---------------------------------------------------------------------
CREATE TABLE sys_role (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50)   NOT NULL,
    role_key   VARCHAR(100)  NOT NULL,       -- 权限串前缀, 如 cashier
    order_num  INT           NOT NULL DEFAULT 0,
    data_scope SMALLINT      NOT NULL DEFAULT 5, -- 1全公司 2自定义(sys_role_dept) 3本部门 4本部门及以下 5本人
    status     SMALLINT      NOT NULL DEFAULT 0,
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_role_key ON sys_role (role_key) WHERE NOT deleted;
COMMENT ON TABLE sys_role IS '角色 (data_scope 承载 本人/本部门/全公司 数据范围)';

-- ---------------------------------------------------------------------
-- 4. sys_menu 菜单/权限点
-- ---------------------------------------------------------------------
CREATE TABLE sys_menu (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id  BIGINT        NOT NULL DEFAULT 0,
    name       VARCHAR(50)   NOT NULL,
    menu_type  SMALLINT      NOT NULL,       -- 0目录 1菜单 2按钮(权限点)
    path       VARCHAR(200),                 -- 与前端路由 path 单源 (§2.2)
    component  VARCHAR(255),
    perms      VARCHAR(100),                 -- 模块:对象:动作 (§1.4)
    icon       VARCHAR(100),
    order_num  INT           NOT NULL DEFAULT 0,
    visible    SMALLINT      NOT NULL DEFAULT 0, -- 0显示 1隐藏
    status     SMALLINT      NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_sys_menu_parent ON sys_menu (parent_id);
COMMENT ON TABLE sys_menu IS '菜单树; menu_type=2 行即权限点, 与 @PreAuthorize 对齐 (§2.6-4)';

-- ---------------------------------------------------------------------
-- 5-7. 关联表 (append-only: 只插入, 禁 UPDATE/DELETE — CI grep 挡)
-- ---------------------------------------------------------------------
CREATE TABLE sys_user_role (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT        NOT NULL,
    role_id    BIGINT        NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_user_role UNIQUE (user_id, role_id)
);
COMMENT ON TABLE sys_user_role IS '用户-角色关联 (append-only)';

CREATE TABLE sys_role_menu (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    role_id    BIGINT        NOT NULL,
    menu_id    BIGINT        NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_role_menu UNIQUE (role_id, menu_id)
);
COMMENT ON TABLE sys_role_menu IS '角色-菜单/权限点关联 (append-only)';

CREATE TABLE sys_role_dept (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    role_id    BIGINT        NOT NULL,
    dept_id    BIGINT        NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_role_dept UNIQUE (role_id, dept_id)
);
COMMENT ON TABLE sys_role_dept IS '角色-部门自定义数据范围 (data_scope=2 时生效, append-only)';

-- ---------------------------------------------------------------------
-- 8. sys_dict_type 字典类型
-- ---------------------------------------------------------------------
CREATE TABLE sys_dict_type (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dict_name  VARCHAR(100)  NOT NULL,
    dict_type  VARCHAR(100)  NOT NULL,
    status     SMALLINT      NOT NULL DEFAULT 0,
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_dict_type ON sys_dict_type (dict_type) WHERE NOT deleted;
COMMENT ON TABLE sys_dict_type IS '字典类型 (DICT 条款载体)';

-- ---------------------------------------------------------------------
-- 9. sys_dict_data 字典数据
-- ---------------------------------------------------------------------
CREATE TABLE sys_dict_data (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dict_type  VARCHAR(100)  NOT NULL,
    dict_label VARCHAR(100)  NOT NULL,
    dict_value VARCHAR(100)  NOT NULL,
    dict_sort  INT           NOT NULL DEFAULT 0,
    tag_type   VARCHAR(20),                  -- EP tag 类型 (success/info/warning/danger)
    is_default BOOLEAN       NOT NULL DEFAULT FALSE,
    status     SMALLINT      NOT NULL DEFAULT 0,
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_sys_dict_data_type ON sys_dict_data (dict_type);
COMMENT ON TABLE sys_dict_data IS '字典数据 (前端 useDict composable 数据源)';

-- ---------------------------------------------------------------------
-- 10. sys_config 系统参数
-- ---------------------------------------------------------------------
CREATE TABLE sys_config (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    config_name  VARCHAR(100) NOT NULL,
    config_key   VARCHAR(100) NOT NULL,
    config_value VARCHAR(500) NOT NULL,
    is_system    BOOLEAN      NOT NULL DEFAULT FALSE,  -- 内置参数禁删
    remark       VARCHAR(500),
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sys_config_key ON sys_config (config_key) WHERE NOT deleted;
COMMENT ON TABLE sys_config IS '系统参数 (key-value)';

-- ---------------------------------------------------------------------
-- 11. sys_oper_log 操作日志 (append-only 审计流水)
-- ---------------------------------------------------------------------
CREATE TABLE sys_oper_log (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title           VARCHAR(50)   NOT NULL,   -- 模块标题
    business_type   SMALLINT      NOT NULL DEFAULT 0, -- 0其它 1新增 2修改 3删除 4授权 5导出 6导入 7强制登出
    method          VARCHAR(200),             -- 类.方法
    request_method  VARCHAR(10),
    request_url     VARCHAR(255),
    oper_id         BIGINT,                   -- 操作人
    oper_name       VARCHAR(50),
    oper_ip         VARCHAR(128),
    oper_param      TEXT,                     -- 入参摘要 (脱敏后)
    json_result     TEXT,                     -- 响应摘要
    status          SMALLINT      NOT NULL DEFAULT 0, -- 0成功 1失败
    error_msg       TEXT,
    cost_ms         INT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_oper_log_time ON sys_oper_log (created_at);
CREATE INDEX idx_sys_oper_log_oper ON sys_oper_log (oper_id);
COMMENT ON TABLE sys_oper_log IS '操作日志 (append-only: 永不 UPDATE/DELETE, 留痕走通用 ChangeLogService)';

-- ---------------------------------------------------------------------
-- 12. sys_login_log 登录日志 (append-only 审计流水)
-- ---------------------------------------------------------------------
CREATE TABLE sys_login_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username    VARCHAR(50)   NOT NULL,
    oper_ip     VARCHAR(128),
    browser     VARCHAR(50),
    os          VARCHAR(50),
    status      SMALLINT      NOT NULL DEFAULT 0, -- 0成功 1失败
    msg         VARCHAR(255),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_login_log_time ON sys_login_log (created_at);
CREATE INDEX idx_sys_login_log_user ON sys_login_log (username);
COMMENT ON TABLE sys_login_log IS '登录日志 (append-only; 防爆破审计面)';

-- ---------------------------------------------------------------------
-- 13. sys_notice 通知公告
-- ---------------------------------------------------------------------
CREATE TABLE sys_notice (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title      VARCHAR(100)  NOT NULL,
    notice_type SMALLINT     NOT NULL DEFAULT 1, -- 1通知 2公告
    content    TEXT,
    status     SMALLINT      NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE sys_notice IS '通知公告 (MSG 模块轮询源之一)';

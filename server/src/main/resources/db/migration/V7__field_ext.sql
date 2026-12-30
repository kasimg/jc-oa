-- =====================================================================
-- V7__field_ext.sql — 自定义字段基座 (scaffold-field-ext T1.1, BR-FIELD-1/2/3)
--   * sys_field_config 定义表 (管理员配置; field_type 1文本 2数字 3日期 4单选 5多选 6字典引用 7文件)
--   * sys_field_data 通用扩展值表 (biz_object+biz_id+data jsonb — 新增字段零 DDL, BR-FIELD-1)
--   * sys_field_config_log 配置变更留痕 (append-only, BR-FIELD-3)
-- =====================================================================

CREATE TABLE sys_field_config (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    biz_object VARCHAR(50)   NOT NULL,      -- 业务对象标识 (project/customer/...)
    field_key  VARCHAR(50)   NOT NULL,
    field_label VARCHAR(50)  NOT NULL,
    field_type SMALLINT      NOT NULL,
    dict_type  VARCHAR(100),                -- field_type=6 字典引用源
    required   BOOLEAN       NOT NULL DEFAULT FALSE,
    order_num  INT           NOT NULL DEFAULT 0,
    status     SMALLINT      NOT NULL DEFAULT 0,
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sys_field_config UNIQUE (biz_object, field_key)
);
COMMENT ON TABLE sys_field_config IS '自定义字段定义 (BR-FIELD-1: 配置即扩展, 零 DDL)';

CREATE TABLE sys_field_data (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    biz_object VARCHAR(50)  NOT NULL,
    biz_id     BIGINT        NOT NULL,
    data       JSONB         NOT NULL,     -- {field_key: value}, 值结构按 field_type
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sys_field_data UNIQUE (biz_object, biz_id)
);
COMMENT ON TABLE sys_field_data IS '自定义字段扩展值 (jsonb; 筛选/分组/导出按需启用 BR-FIELD-2)';

CREATE TABLE sys_field_config_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    config_id  BIGINT        NOT NULL,
    action     VARCHAR(20)   NOT NULL,     -- create/update/toggle
    snapshot   JSONB         NOT NULL,     -- 变更后定义快照 (BR-FIELD-3)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE sys_field_config_log IS '字段配置留痕 (append-only)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 系统管理 → 字段配置
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (180, 100, '字段配置', 1, '/system/field', 'system/field/index', 'system:field:list', 80, 0, 0),
    (181, 180, '新增字段', 2, NULL, NULL, 'system:field:create', 10, 0, 0),
    (182, 180, '编辑字段', 2, NULL, NULL, 'system:field:update', 20, 0, 0),
    (183, 180, '停用字段', 2, NULL, NULL, 'system:field:toggle', 30, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 180), (1, 181), (1, 182), (1, 183);

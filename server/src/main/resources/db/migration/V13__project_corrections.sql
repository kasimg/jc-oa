-- V13: project 校正 (t1.3, 对齐 app/assets/js/pages/projects.js + db/03_project.sql)
--   prj_project 补 app 表单缺列:
--     customer_id   客户 (app 必填 select; 列表显示简称; 逻辑引用 cus_customer, 服务层校验)
--     pm            项目负责人 (app 必填; 存姓名文本, 选人控件随成员/数据范围域升级, V10 划界延续)
--     insider_count 内部成员数 (计入总人力, app: insiders)
--   新表 prj_pricing 计价配置 (app §3.2.3: 1 项目多行; 类型/单位/环节可留空后补;
--     两价空=null=价未定, 区别于 0=不计价; done_qty 预留日报汇总, 本期不开维护口)
--   新表 prj_change_log 主档/计价变更留痕 (app doUpdate 逐字段 原值→新值; append-only)
--   字典种子: 数据类型/计价单位 (空类型, 选项由字典管理维护, 整合版未枚举不编造)

ALTER TABLE prj_project ADD COLUMN customer_id BIGINT;
ALTER TABLE prj_project ADD COLUMN pm VARCHAR(100);
ALTER TABLE prj_project ADD COLUMN insider_count INT NOT NULL DEFAULT 0;
CREATE INDEX idx_prj_project_customer ON prj_project (customer_id);

CREATE TABLE prj_pricing (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id         BIGINT        NOT NULL,
    data_type          VARCHAR(100),              -- 数据类型 (字典 data_type; 可留空后补 BR-PRO-11)
    unit               VARCHAR(50),               -- 计价单位 (字典 unit; 可留空后补)
    stage              VARCHAR(100),              -- 项目环节 (来自本项目验收环节配置, 可留空后补)
    ar_price           NUMERIC(14,4),             -- 承接单价 AR 客户→我司 (NULL=价未定, BR-PRICE-1)
    ap_price           NUMERIC(14,4),             -- 执行价 AP 我司→供应商 (NULL=价未定)
    est_qty            NUMERIC(18,2) NOT NULL DEFAULT 0,  -- 客户预估量 (app 必填)
    done_qty           NUMERIC(18,2) NOT NULL DEFAULT 0,  -- 已完成量 (预留日报汇总 BR-DR-1, 本期恒 0)
    supplier_headcount INT           NOT NULL DEFAULT 0, -- 供应商人数 (计入总人力)
    sort_no            INT           NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_prj_pricing ON prj_pricing (project_id, sort_no);
COMMENT ON TABLE prj_pricing IS '项目计价配置 (app §3.2.3; 组合被供应商引用后锁定三字段的规则随「供应商与量」域)';

CREATE TABLE prj_change_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id  BIGINT      NOT NULL,
    field_key   VARCHAR(50) NOT NULL,
    old_value   VARCHAR(500),
    new_value   VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_prj_change_log ON prj_change_log (project_id, created_at DESC);
COMMENT ON TABLE prj_change_log IS '项目主档/计价变更留痕 (app 维护项目信息逐字段留痕; append-only)';

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('数据类型', 'data_type', 0, '计价行数据类型数据源 (选项由字典管理维护, 整合版未枚举)');

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('计价单位', 'unit', 0, '计价行计价单位数据源 (选项由字典管理维护, 整合版未枚举)');

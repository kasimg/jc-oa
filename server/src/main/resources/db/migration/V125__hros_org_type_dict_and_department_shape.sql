-- =====================================================================
-- V125__hros_org_type_dict_and_department_shape.sql
--   组织+人事 B 档完全复刻 · 第 3 刀「组织后端·骨架层升级」1/6 —— 组织类型字典 + 部门全形态列
--
--   * hros_org_type            组织类型字典, 13 预置类全量实样 (org.md §2.6, key 10 缺位照原样)。
--                              只读 —— 翻案依据 org.md §7.2: 原站租户侧启停写口 POST/PUT 全 405 不可观测,
--                              复刻改只读字典, 「租户内可启停」原推断作废、启停配置留沙箱自定。
--   * hros_department          真名列对齐 §7.1: code 改名 serial_no (组织编码, 全租户唯一查重拦照旧);
--                              加 category (组织类型键, 公司/部门等类型混合挂树无层级约束照实测 seq=35);
--                              status 反向编号: 部门 2=启用 (实测 §7.1 原推断有误钉正), 1=停用为沙箱裁量;
--                              open_date/close_date/close_reason (停用链, 必填性在写侧拦);
--                              short_name/ability/remark/is_virtual 照 §7.1 行对象实测键;
--                              leader_emp_id/branch_leader_emp_id (负责人改 emp_id 引用, 台账 §1 判据,
--                              文本名列保留为快照回显); manning 部门单值编制 (编制翻案双粒度之一, 7/6 回填)。
--   * hros_org_change_history  部门变更留痕 (§7.1 history/list: content 中文一句 + 毫秒时间戳形态)。
--
--   兼容纪律: 老列数据全部就地回填 (serial_no 沿用原 code 值; open_date 回填建号日 —— 原站缺省落
--   租户账期日不可观测, 沙箱按建号日属规格裁量), 老前端读面在后端刀期间不 500。
-- =====================================================================

CREATE TABLE hros_org_type (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type_key    SMALLINT     NOT NULL,          -- 原站键值 (1 公司/2 部门/3 业务实体/4 事业部/5 分支机构/
                                                -- 6 子公司/7 分公司/8 区域/9 虚拟组织/11 项目组/12 门店/
                                                -- 13 网点/14 办公室; 10 缺位照原样保留)
    name        VARCHAR(50)  NOT NULL,
    sort        INT          NOT NULL DEFAULT 0,
    is_default  BOOLEAN      NOT NULL DEFAULT FALSE,
    is_used     BOOLEAN      NOT NULL DEFAULT TRUE,  -- 只读字典列 (沙箱无启停写口, 恒真)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_org_type_key ON hros_org_type (type_key) WHERE deleted = FALSE;
COMMENT ON TABLE hros_org_type IS '组织类型字典 (13 预置类, 只读 —— 翻案依据 org.md §7.2)';

INSERT INTO hros_org_type (type_key, name, sort, is_default) VALUES
    (1,  '公司',     1,  FALSE),
    (2,  '部门',     2,  TRUE),
    (3,  '业务实体', 3,  FALSE),
    (4,  '事业部',   4,  FALSE),
    (5,  '分支机构', 5,  FALSE),
    (6,  '子公司',   6,  FALSE),
    (7,  '分公司',   7,  FALSE),
    (8,  '区域',     8,  FALSE),
    (9,  '虚拟组织', 9,  FALSE),
    (11, '项目组',   10, FALSE),
    (12, '门店',     11, FALSE),
    (13, '网点',     12, FALSE),
    (14, '办公室',   13, FALSE);

-- 部门/组织表真名列对齐 + 全形态列
ALTER TABLE hros_department RENAME COLUMN code TO serial_no;
-- 原站 add 必填仅 name (§7.1), 编码传了才查重 —— V100 的 NOT NULL 放开
ALTER TABLE hros_department ALTER COLUMN serial_no DROP NOT NULL;
DROP INDEX uk_hros_department_code;
CREATE UNIQUE INDEX uk_hros_department_serial_no ON hros_department (serial_no) WHERE deleted = FALSE;

ALTER TABLE hros_department
    ADD COLUMN category             SMALLINT NOT NULL DEFAULT 2,
    ADD COLUMN status               SMALLINT NOT NULL DEFAULT 2,
    ADD COLUMN open_date            DATE,
    ADD COLUMN close_date           DATE,
    ADD COLUMN close_reason         VARCHAR(500),
    ADD COLUMN short_name           VARCHAR(15),
    ADD COLUMN ability              VARCHAR(500),
    ADD COLUMN remark               VARCHAR(200),
    ADD COLUMN is_virtual           BOOLEAN  NOT NULL DEFAULT FALSE,
    ADD COLUMN leader_emp_id        BIGINT,
    ADD COLUMN branch_leader_emp_id BIGINT,
    ADD COLUMN manning              INT      NOT NULL DEFAULT 0;

ALTER TABLE hros_department
    ADD CONSTRAINT ck_hros_department_manning CHECK (manning >= 0);

COMMENT ON COLUMN hros_department.serial_no IS '组织编码 (原站真名 serial_no, 全租户未删行唯一, 重复拦 §7.1 30009 同款)';
COMMENT ON COLUMN hros_department.category  IS '组织类型键 (hros_org_type.type_key); 类型混合挂树无层级约束照实测';
COMMENT ON COLUMN hros_department.status    IS '部门状态反向编号: 2=启用 (实测 §7.1; 岗位侧 1=启用 两实体体系相反勿共用枚举)';
COMMENT ON COLUMN hros_department.manning   IS '部门单值编制 (编制翻案双粒度之一, 旧部门×职级行名额合计回填见 V127)';

-- 启用日期回填: 原站 add 缺省落租户账期日 (观测 2026-09-30, 非操作当日, 不可复刻值),
-- 沙箱按建号日回填属规格裁量。
UPDATE hros_department SET open_date = created_at::date WHERE open_date IS NULL;

-- 部门变更留痕 (§7.1: 创建/停用/启用/改名/改类型/改启用日期/加开票信息全有记录)
CREATE TABLE hros_org_change_history (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    department_id BIGINT       NOT NULL,
    content       VARCHAR(500) NOT NULL,   -- 中文一句 (含操作人姓名快照, 写时落定)
    link          VARCHAR(200),            -- 原站行含 link/link_text (深链), 沙箱预留
    link_text     VARCHAR(50),
    remark        VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_org_history_department ON hros_org_change_history (department_id);
COMMENT ON TABLE hros_org_change_history IS '组织变更记录 (history/list 行形态: content 一句 + add_dt 毫秒)';

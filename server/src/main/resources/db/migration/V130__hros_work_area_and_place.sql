-- =====================================================================
-- V130__hros_work_area_and_place.sql — 组织域骨架层 3b 段 4「工作区域 / 工作地点」
--
--   * hros_work_area         工作区域树 (原站 work_area/*, §7.7): parent_id 定归属,
--                            level 1..3 (第 4 级原站拦 10208「工作区域层级暂只支持3级」,
--                            DB CHECK 同口径兜底); name/sort 照行形态。
--   * hros_work_area_history 工作区域变更留痕 (原站 work_area/history 行同职务形态:
--                            content 中文一句 + action_dt 毫秒 + 操作人; append-only 只插不改)。
--   * hros_work_place        工作地点 (原站 work_place/*, §7.7): name/address 必填,
--                            province_id 必填, city_id 可空; sort 排序。
--   * 区划 id 偏离说明: 原站 province/city 用内部区划 id 体系, 有效值来源不可观测
--     (§7.7「前端内置区划表未挖」)。沙箱改用 GB/T 2260 行政区划码 (6 位字符串) 的
--     小型省市字典 (OrgWorkDistrictConstants, 仅演示用几个真实省市), 不做全量区划。
--   * 空树虚拟根 unknown_group 不入库: 读侧空数据时现造 (与 company_setting 的
--     unknown_group 基线一致), 避免虚拟节点进业务表污染 parent 链。
--   * 工作区域不设名称唯一索引: 原站建改口未见重名拦截观测, 不同上级下同名可并存。
-- =====================================================================

CREATE TABLE hros_work_area (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id   BIGINT,                            -- 空 = 根区域 (层级 1)
    name        VARCHAR(50) NOT NULL,
    level       SMALLINT    NOT NULL DEFAULT 1,    -- 1..3, 第 4 级原站 10208 拦
    sort        INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_hros_work_area_level CHECK (level BETWEEN 1 AND 3)
);
CREATE INDEX idx_hros_work_area_parent ON hros_work_area (parent_id);
CREATE INDEX idx_hros_work_area_sort ON hros_work_area (sort, id);
COMMENT ON TABLE hros_work_area IS '工作区域树 (原站 work_area/*; 层级上限 3, unknown_group 虚拟根不入库)';
COMMENT ON COLUMN hros_work_area.level IS '层级 1..3 (原站第 4 级拦 10208「工作区域层级暂只支持3级」)';

CREATE TABLE hros_work_area_history (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    area_id     BIGINT       NOT NULL,
    content     VARCHAR(500) NOT NULL,   -- 中文一句 (含操作人姓名快照, 写时落定)
    action_type VARCHAR(20)  NOT NULL,   -- create / rename (原站 action_type 值型不可观测, 沙箱自定)
    action_name VARCHAR(50)  NOT NULL,   -- 操作人显示名快照 (原站行 action_name)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_work_area_history_area ON hros_work_area_history (area_id);
COMMENT ON TABLE hros_work_area_history IS '工作区域变更留痕 (原站 work_area/history 行形态; append-only 只插不改)';

CREATE TABLE hros_work_place (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    address     VARCHAR(200) NOT NULL,              -- 原站 create 必填 «详细地址» (§7.7 字段表未列, 实测必填)
    province_id VARCHAR(20)  NOT NULL,              -- GB/T 2260 省份码 (原站内部区划 id 不可观测, 偏离见头注)
    city_id     VARCHAR(20),                        -- GB/T 2260 城市码, 可空 (§7.7 create 必填链 +city_id)
    sort        INT          NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_work_place_sort ON hros_work_place (sort, id);
CREATE INDEX idx_hros_work_place_city ON hros_work_place (city_id);
COMMENT ON TABLE hros_work_place IS '工作地点 (原站 work_place/*; 区划用 GB/T 2260 码, 原站内部 id 不可观测)';
COMMENT ON COLUMN hros_work_place.address IS '详细地址 (原站 create 必填, §7.7 实测补录)';

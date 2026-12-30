-- =====================================================================
-- V124__hros_admin_asset_schema.sql — hros 复刻「台账留桩·行政管理登记簿」
--   定位 = 台账桩: 列表 + 登记 + 编辑 + 报废/领用/归还流转; 采购/盘点/维修工单刻意不做。
--   * hros_adm_asset  行政资产台账: 资产编号未删行内唯一 (代码闸 ADM-1002 + partial unique 兜底);
--     类别 1 办公设备 / 2 办公用品 / 3 印章证照;
--     状态 1 在用 / 2 闲置 / 3 报废 —— 登记默认闲置, 状态只经 报废/领用/归还 三动作流转
--     (save 不碰状态列, 同招聘候选人「建档/编辑不碰状态」口径);
--     报废 = 终态 (ADM-1006); 领用挂 holder_employee_id (可空, 归还清空走 lambdaUpdate 显式 set null)。
--   〔与 jc-oa 一期 asset 域的区别〕一期是流程化固资 (借用/维修审批流), 本表是无流程纯登记簿,
--   表名/类名/端点全程加 adm 前缀避开一期撞名。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V118/V122)。
-- =====================================================================

CREATE TABLE hros_adm_asset (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    asset_no            VARCHAR(50)  NOT NULL,          -- 资产编号 (未删行内唯一, 写侧 ADM-1002)
    asset_name          VARCHAR(100) NOT NULL,          -- 资产名称
    category            SMALLINT     NOT NULL CHECK (category IN (1, 2, 3)), -- 1 办公设备/2 办公用品/3 印章证照
    status              SMALLINT     NOT NULL DEFAULT 2 CHECK (status IN (1, 2, 3)), -- 1 在用/2 闲置/3 报废
    holder_employee_id  BIGINT,                         -- 领用员工 (hros_employee 逻辑外键, 闲置 = null)
    remark              VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_adm_asset_no ON hros_adm_asset (asset_no) WHERE deleted = FALSE;
CREATE INDEX idx_hros_adm_asset_holder ON hros_adm_asset (holder_employee_id);
COMMENT ON TABLE hros_adm_asset IS '行政资产登记簿 (台账桩: 无采购/盘点/维修流程; 报废终态, 领用归还直改状态与领用人)';

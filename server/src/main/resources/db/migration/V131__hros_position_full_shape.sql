-- =====================================================================
-- V131__hros_position_full_shape.sql — 组织域 3c-1 段 1「岗位全字段 + 停用/还原」
--
--   * hros_position 由 3b 最小面扩成原站 job_title/info 行全集 (§7.3):
--     编号/别名/学历要求/职责/任职要求/管理岗·关键岗·研发岗三标记/
--     岗编开关 + 编制数/停用周期/类别/职级范围三键/汇报关系文本快照/备注。
--   * 列名对齐原站键名 (job_title_number / job_title_group_id / duty /
--     default_job_level_id): 3b 的 code/category_id/description/job_level_id 四列
--     直接改名迁入, 不另立同名新列 (避免双份真值); 旧前端契约由读视图别名兜住。
--   * 岗位编号: 原站实测重复不拦 (§7.3 seq=135~136/140)。沙箱沿用既有
--     「未删行内唯一」约束作**有意偏离**, 仅对非空编号生效 (空串可并存, 对齐原站
--     job_title_number="" 的多行实样); 文案仍走 ORG-1022。
--   * status 1=启用 / 2=停用 (§7.3), 与部门 2=启用/1=停用**反向**, 勿共用枚举。
--   * 存量行 status 回填 1, open_date 回填建号日 (created_at::date)。
--   * job_level_top_id / job_level_floor_id / default_job_level_id 本段只存列,
--     范围联动的写口与校验在 3c-2 (任务书口径)。
--   * parent_job_title_text / children_job_title_text 是汇报关系快照, 写口在 3c-2;
--     本段随 save 原样存取, 不反查关系表。
-- =====================================================================

ALTER TABLE hros_position RENAME COLUMN code TO job_title_number;
ALTER TABLE hros_position RENAME COLUMN category_id TO job_title_group_id;
ALTER TABLE hros_position RENAME COLUMN description TO duty;
ALTER TABLE hros_position RENAME COLUMN job_level_id TO default_job_level_id;
ALTER INDEX idx_hros_position_category RENAME TO idx_hros_position_group;

-- 编号可空 (原站 add 必填仅 name): 空串缺省, 唯一索引只罩非空编号
ALTER TABLE hros_position ALTER COLUMN job_title_number SET DEFAULT '';
ALTER TABLE hros_position ALTER COLUMN job_title_group_id DROP NOT NULL;
DROP INDEX uk_hros_position_code;
CREATE UNIQUE INDEX uk_hros_position_number ON hros_position (job_title_number)
    WHERE deleted = FALSE AND job_title_number <> '';

ALTER TABLE hros_position
    ADD COLUMN alias                      VARCHAR(100)  NOT NULL DEFAULT '',
    ADD COLUMN education_requirement      VARCHAR(200)  NOT NULL DEFAULT '',
    ADD COLUMN job_title_requirement      VARCHAR(1000) NOT NULL DEFAULT '',
    ADD COLUMN is_management              BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN is_key_role                BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN is_developer               BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN is_limit_manning           BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN manning                    INT,
    ADD COLUMN status                     SMALLINT      NOT NULL DEFAULT 1,
    ADD COLUMN open_date                  DATE,
    ADD COLUMN close_date                 DATE,
    ADD COLUMN close_reason               VARCHAR(500)  NOT NULL DEFAULT '',
    ADD COLUMN job_level_top_id           BIGINT,
    ADD COLUMN job_level_floor_id         BIGINT,
    ADD COLUMN parent_job_title_text      VARCHAR(1000) NOT NULL DEFAULT '',
    ADD COLUMN children_job_title_text    VARCHAR(1000) NOT NULL DEFAULT '',
    ADD COLUMN remark                     VARCHAR(500)  NOT NULL DEFAULT '';

ALTER TABLE hros_position
    ADD CONSTRAINT ck_hros_position_status CHECK (status IN (1, 2)),
    ADD CONSTRAINT ck_hros_position_manning CHECK (manning IS NULL OR manning BETWEEN 0 AND 999999);

-- 存量回填: 全部视为启用; 建号日 = 创建日期
UPDATE hros_position SET status = 1 WHERE status IS NULL;
UPDATE hros_position SET open_date = created_at::date WHERE open_date IS NULL;

CREATE INDEX idx_hros_position_status ON hros_position (status);
COMMENT ON TABLE hros_position IS '岗位主档 (原站 job_title/* 行全集; status 1启用/2停用, 与部门反向)';

-- 岗位变更留痕 (原站 job_title/history/list: content 中文一句 + add_dt 毫秒, append-only)
CREATE TABLE hros_position_history (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_title_id BIGINT       NOT NULL,
    content      VARCHAR(500) NOT NULL,   -- 中文一句 (含操作人姓名快照, 写时落定)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_position_history_job_title ON hros_position_history (job_title_id);
COMMENT ON TABLE hros_position_history IS '岗位变更留痕 (创建/改名/停用/启用; append-only 只插不改)';
COMMENT ON COLUMN hros_position.job_title_number IS '岗位编号; 原站不查重, 沙箱非空值未删行内唯一 (有意偏离)';
COMMENT ON COLUMN hros_position.job_title_group_id IS '岗位类别 (hros_job_category), 可空 = 未分类';
COMMENT ON COLUMN hros_position.status IS '1=启用 / 2=停用 (原站 §7.3; 部门实体反向, 禁共用枚举)';
COMMENT ON COLUMN hros_position.manning IS '编制数 0~999999; is_limit_manning 为岗编开关, 超缺编按 current_emp_count 现算';
COMMENT ON COLUMN hros_position.parent_job_title_text IS '汇报关系父岗文本快照 (3c-2 写口)';
COMMENT ON COLUMN hros_position.children_job_title_text IS '汇报关系子岗文本快照 (3c-2 写口)';

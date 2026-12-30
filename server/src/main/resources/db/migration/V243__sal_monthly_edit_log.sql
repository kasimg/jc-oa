-- =====================================================================
-- V240__sal_monthly_edit_log.sql — 刀 C-2 薪资整表网格 + 覆盖贴片 (定案 14/15):
--   薪资行级编辑留痕表 (append-only, 值变即落痕不抵消 —— 改回原值也是两条记录)。
--   三来源 (PayrollMonthlyEditSourceEnum): 1 direct 固定列/手填部分持久值直改 ·
--   2 override 引擎列覆盖贴片写入 · 3 revert 恢复 (手动恢复/重算冲销, 原因落 reason)。
--   贴片本体不建独立表: 行上覆盖列+原值列 (item_values 快照 Column 增 overridden/
--   origAmount 两可空字段, PayrollCalcSupport 单源) —— 导出/工资条/自助工资条等
--   item_values 读链零改动即见生效值, 重算 = 引擎重写自然冲销 + 本表落 revert 痕;
--   append-only 痕与贴片生命周期职责分表 (定案 15 留痕多层②)。
--   op_log (模块词面层) 与本表 (行级结构化层) 并存不互替。
-- =====================================================================

CREATE TABLE hros_sal_monthly_edit_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    monthly_id    BIGINT        NOT NULL, -- 月度计薪单 (hros_sal_monthly 逻辑外键)
    employee_id   BIGINT        NOT NULL, -- 员工行 (冗余快照, 按人翻痕迹免 join)
    item_id       BIGINT        NOT NULL, -- 薪资项目 (列)
    item_name     VARCHAR(100)  NOT NULL, -- 项目名快照 (动作时点, 改名不回写)
    value_kind    SMALLINT      NOT NULL, -- 计算类型 (动作时点快照, PayrollItemValueKindEnum)
    old_amount    NUMERIC(12,2),          -- 变更前生效值 (贴片格 = 覆盖值/直改前值)
    new_amount    NUMERIC(12,2),          -- 变更后生效值
    source        SMALLINT      NOT NULL CHECK (source IN (1, 2, 3)),
    reason        VARCHAR(200),           -- 冲销/恢复原因 (revert 行必填语义; direct/override 空)
    operator_name VARCHAR(50)   NOT NULL, -- 操作人昵称快照 (会话取, 禁前端传)
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);

COMMENT ON TABLE hros_sal_monthly_edit_log IS
    '薪资行级编辑留痕 (C-2 贴片刀; append-only 值变即落痕, direct/override/revert 三来源)';

CREATE INDEX idx_hros_sal_mel_monthly_item
    ON hros_sal_monthly_edit_log (monthly_id, item_id, id DESC);

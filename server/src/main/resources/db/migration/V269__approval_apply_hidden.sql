-- =====================================================================
-- V269__approval_apply_hidden.sql — 审批发起单源化 (2026-11-16 拍板):
--   * hros_approval_custom_type + apply_hidden: 发起停发闸 —— 只挡「新发起」
--     (提交口 + 发起下拉 launchable 投影), 设计器/流程列表的展示态不变;
--     与 enabled 语义独立 (enabled = 停用, 行级启停; apply_hidden = 该型暂停
--     从发起清单出现, 典型 = 入口在业务模块的型或已收摊的型)。
--   * 薪酬三型 100/101/103 (发起入口在薪酬模块) 与公出 10 (收摊, 出差 11 为
--     唯一出差) 置 hidden; 其余预设行/自建行默认可发起 (列缺省 FALSE)。
--   * 10 号 name 幂等回名「公出」(存量库若有他名一并收口, 只动 form_type=10
--     一行; 名称是活标签, 历史单类型列回显随行名)。
--   幂等: ADD COLUMN 随迁移一次性落库 (Flyway 版本表防重放); 两条 UPDATE
--   均按 form_type 圈行, 重跑零副作用。
-- =====================================================================

ALTER TABLE hros_approval_custom_type ADD COLUMN apply_hidden BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN hros_approval_custom_type.apply_hidden IS
    '发起停发闸 (只挡新发起: 发起下拉不出现 + 提交口拒; 设计器/列表演示态不变; 与 enabled 语义独立)';

UPDATE hros_approval_custom_type SET apply_hidden = TRUE WHERE form_type IN (100, 101, 103, 10);

UPDATE hros_approval_custom_type SET name = '公出' WHERE form_type = 10;

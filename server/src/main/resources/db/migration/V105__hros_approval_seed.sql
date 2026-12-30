-- =====================================================================
-- V105__hros_approval_seed.sql — 审批演示种子 (前端联调 / 人工测试用)
--   1) 3 个演示用户进既有 sys_user 体系 (红线: 不造平行用户表); 口令列填认证侧
--      同款「恒不匹配」桩哈希 (SystemConstants.DUMMY_PASSWORD_HASH 同值) —— 演示
--      账号只承接审批人/申请人身份与显示名, 不可登录 (登录冒烟统一用 admin)。
--   2) 3 张单据覆盖状态机三档: 1 审批中 (两级链) / 2 已通过 / 3 已驳回。
--      不挂 admin —— Flyway 先于 AdminBootstrapRunner 执行, 迁移期 admin 行不存在。
--   人名一律「张三/李四」类假名, 手机 199 虚号, 邮箱 .example.test, 无真实数据。
-- =====================================================================

-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
SELECT setval('sys_user_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_user), 1));

INSERT INTO sys_user (username, nickname, user_type, phone, password, status, remark)
VALUES
    ('seed_apr01', '审批张三', 0, '19900000101',
     '$2a$10$9OGaRsnMC7dmMAm7x7b0pe1QYQy2hxsFzXKBrrtUecm.Rk/J8TUKS', 0, '演示: 审批域用户 (不可登录)'),
    ('seed_apr02', '审批李四', 0, '19900000102',
     '$2a$10$9OGaRsnMC7dmMAm7x7b0pe1QYQy2hxsFzXKBrrtUecm.Rk/J8TUKS', 0, '演示: 审批域用户 (不可登录)'),
    ('seed_apr03', '审批王五', 0, '19900000103',
     '$2a$10$9OGaRsnMC7dmMAm7x7b0pe1QYQy2hxsFzXKBrrtUecm.Rk/J8TUKS', 0, '演示: 审批域用户 (不可登录)');

-- 单据 1: 张三请病假 (两级链: 李四 → 王五, 当前停在李四)
INSERT INTO hros_approval_form
    (form_type, status, applicant_user_id, reason, start_date, end_date, undo_reason)
VALUES
    (9, 1, (SELECT id FROM sys_user WHERE username = 'seed_apr01'),
     '演示: 感冒请假两天', DATE '2026-10-28', DATE '2026-10-29', NULL);

INSERT INTO hros_approval_step (form_id, seq, approver_user_id, action, comment, acted_at)
VALUES
    ((SELECT id FROM hros_approval_form WHERE reason = '演示: 感冒请假两天'),
     1, (SELECT id FROM sys_user WHERE username = 'seed_apr02'), NULL, NULL, NULL),
    ((SELECT id FROM hros_approval_form WHERE reason = '演示: 感冒请假两天'),
     2, (SELECT id FROM sys_user WHERE username = 'seed_apr03'), NULL, NULL, NULL);

UPDATE hros_approval_form
   SET current_step_id = (SELECT s.id FROM hros_approval_step s
                          WHERE s.form_id = hros_approval_form.id AND s.seq = 1),
       current_approver_user_id = (SELECT s.approver_user_id FROM hros_approval_step s
                          WHERE s.form_id = hros_approval_form.id AND s.seq = 1)
 WHERE reason = '演示: 感冒请假两天';

-- 单据 2: 李四加班单 (已通过, 张三同意)
INSERT INTO hros_approval_form
    (form_type, status, applicant_user_id, reason, start_date, end_date)
VALUES
    (12, 2, (SELECT id FROM sys_user WHERE username = 'seed_apr02'),
     '演示: 版本上线夜间加班', DATE '2026-10-16', DATE '2026-10-16');

INSERT INTO hros_approval_step (form_id, seq, approver_user_id, action, comment, acted_at)
VALUES
    ((SELECT id FROM hros_approval_form WHERE reason = '演示: 版本上线夜间加班'),
     1, (SELECT id FROM sys_user WHERE username = 'seed_apr01'), 2, '演示: 同意, 记得调休', now());

-- 单据 3: 王五公出单 (驳回终局, 张三驳回带意见)
INSERT INTO hros_approval_form
    (form_type, status, applicant_user_id, reason, start_date, end_date)
VALUES
    (10, 3, (SELECT id FROM sys_user WHERE username = 'seed_apr03'),
     '演示: 赴邻市办事一天', DATE '2026-10-20', NULL);

INSERT INTO hros_approval_step (form_id, seq, approver_user_id, action, comment, acted_at)
VALUES
    ((SELECT id FROM hros_approval_form WHERE reason = '演示: 赴邻市办事一天'),
     1, (SELECT id FROM sys_user WHERE username = 'seed_apr01'), 3, '演示: 事由不充分, 驳回', now());

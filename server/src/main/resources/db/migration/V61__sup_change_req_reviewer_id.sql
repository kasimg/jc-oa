-- V61: 供应商变更单审批人账号 (2026-10-19): 审批人此前只落 reviewed_by 昵称串, 读侧流程流转
--   想「姓名（账号）」防重名 (0924-2 甲方口径, 结算/报销/通用流已落) 却无账号可喂, 占位「（—）」
--   被误读成「(一)」。落 sys_user.id 不落串: 改名自动跟随, 读侧反查 username 直出。
--   只在新审批时经会话提取落值, 旧单 NULL = 账号未知, 回显纯姓名 (不回填: 「管理员」昵称
--   对 sys_user 38/39 两行, 回填有歧义; 现状显示本就是纯姓名, 等价)。
ALTER TABLE sup_change_req ADD COLUMN reviewer_id bigint;
COMMENT ON COLUMN sup_change_req.reviewer_id IS '审批人 sys_user.id (会话提取, 只在新审批落; 旧单 NULL=账号未知)';

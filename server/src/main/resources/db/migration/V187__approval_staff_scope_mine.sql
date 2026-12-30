-- =====================================================================
-- V187__approval_staff_scope_mine.sql — 审批演示角色数据域收窄 (张三越权修复 P0)
--   背景: V106 种「审批协作」角色时 data_scope 顺手填了若依默认 1 (全部), 而该列在业务域
--   是 mine 行裁总开关 (RoleViewService.scopeOf 判 1→all; BootstrapNarrower 对 scope=all
--   角色整体跳过行裁) —— 审批演示号 seed_apr01..03 登录 web/app 看见全量项目/合同/结算
--   申请/结算单/催办 (customers 键因 denyBases 含 employee 整键不发, 症状集中在项目)。
--   审批链有独立身份闸 (发起 APR-1094 / 动作 APR-1030), 不需要 scope=all; 检查报告与
--   拍板见 docs/任务计划-app客户项目权限-2026-10-30.md (Q4c: 越权先堵, 「审批人看单据
--   关联项目」走 governance §12.5 正门另立待办)。
--   5=本人 (预置 employee/pm 同值) → 回落 employee 基线 mine; 幂等, 其余角色零影响,
--   hros 四域档位轨读 sys_user.data_scope (governance §12) 与本列无关。
-- =====================================================================

UPDATE sys_role
   SET data_scope = 5,
       remark = '演示: 审批域可登录用户角色 (发起/处理审批 + 审批中心菜单), V106 播种 V187 数据域收窄 mine'
 WHERE role_key = 'approval_staff'
   AND data_scope <> 5;

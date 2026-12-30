-- =====================================================================
-- V270__dict_payway_rename.sql — 字典类型 payWay 显示名「付款方式」→「付款周期」
--
--   背景 (2026-11-17 审批流设计器刀4): dev 库两本字典同名「付款方式」——
--   payWay (结算付款周期: 月中/月末/各半) 与 pay_method (V239 付款流程的付款方式:
--   银行卡/现金/汇票…), 审批模板绑字典时二选一撞名、极易绑错。
--   **只改词面不改任何逻辑**: dict_type 键名 payWay、三条 dict_value
--   (MONTHLY_MID/MONTHLY_END/HALF_HALF)、后端 CODE_BOUND_CODES/DISPLAY_CODES 白名单、
--   前端 CODE_BOUND_DICTS 键、结算域 settle_apply.pay_way 列与 SettleMapping 全部不动。
--   幂等: 按 dict_type 定位, 重跑无副作用; 前端 biz/dict.ts CODE_BOUND_DICTS 与
--   system.seed.ts 同批改词。
-- =====================================================================

UPDATE sys_dict_type
   SET dict_name = '付款周期',
       remark    = '结算付款周期 (原「付款方式」2026-11-17 改名; dict_value 存内部码 MONTHLY_MID…, DICT 输出 {t,v})'
 WHERE dict_type = 'payWay'
   AND deleted = FALSE;

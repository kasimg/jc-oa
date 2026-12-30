-- V264__msg_route_supplier_jump_fix.sql — 供应商消息 jump_url 死链修复 (2026-11-15 收编小刀):
-- ① site 渠道 jump_url 死链: /portal/settle 在 web 主站不存在 (web router 无 /portal 段; /portal/*
--    是 partner 独立站的前缀, 主站命中通配 redirect '/'), 供应商账号点站内信落不到页 —— 改指
--    web /settle (供应商会话行裁同源, 落列表不越权)。
-- ② 一网打尽按值改, 不点名模板: V75 两行 (supplier_confirm / settle_apply_done) +
--    V160 五行 (settle_bill_approved/returned/rejected/paid/pay_failed), 共 7 行。
-- ③ 幂等: WHERE 按旧值匹配, 重跑零变化。supplier_confirm 的 push 路由行本迁移不补 ——
--    V81 明定「供应商环节一律 PC/门户, 不出 app」, 语义仍成立 (总板该条同步注明维持 V81)。
UPDATE sys_msg_route SET jump_url = '/settle' WHERE jump_url = '/portal/settle';

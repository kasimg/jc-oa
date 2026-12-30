-- V79 (权限目录根治 T2, 2026-10-22): 补 act:flow:act 目录行 —— hr(10) 载体 V73 有意授此点
--   (seed auth.sql §4 role 10 在档) 但目录无行, UI 权限树不渲染该节点 → 保存静默剥 (hr 审批
--   403 复发), 直连全量保存报 SYS-0105。四环核对: 树节点缺 (本迁移补); 后端闸已有
--   (@RequiresPoint(FlowConstants.ACT_POINT), FlowController approve/reject/urge); can 通路已通
--   (hr 载体直出; admin 基线 PointGate 恒通; ADMIN_EXTRA_CAN 只补「目录外」键, 本点入目录后不适用);
--   留痕轨不补 (V73 授权先例走载体, sys_role_menu 是粗粒度索引随下次保存由 grantIndex 自动追加)。
--   挂 1192 page:flowtodo (待我审批页, 审批动作发生地) 名下照 1230 act:asset.repairClose 挂页面行
--   先例 (visible=1 隐藏行)。授权不动: hr 已持, 其余角色要用走权限页勾选。seed auth.sql 同批双写
--   (V48 纪律, 防 seed 重放抹键)。幂等只增: ON CONFLICT DO NOTHING, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1232, 1192, '审批通过 / 驳回 / 催办（流程审批动作闸）', 2, NULL, NULL, 'act:flow:act', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), (SELECT MAX(id) FROM sys_menu));

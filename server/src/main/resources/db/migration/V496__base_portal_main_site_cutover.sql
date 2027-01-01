-- =====================================================================
-- V496__base_portal_main_site_cutover.sql — 收口主 OA 旧基地双维护菜单入口
--   * 依据 ADR-0031：主 OA 侧边栏隐藏 menu:base-operating 与 menu:base-daily
--     （visible = 1 隐藏侧边栏展示，同时保留路由可访问以呈现基地门户迁移引导页，
--      消除历史站内信或收藏夹死链）。
--   * 严格保留主站 menu:base（基地管理启停开关）及项目/财务侧联动入口不动。
-- =====================================================================

UPDATE sys_menu
   SET visible = 1
 WHERE perms IN ('menu:base-operating', 'menu:base-daily')
   AND visible <> 1;

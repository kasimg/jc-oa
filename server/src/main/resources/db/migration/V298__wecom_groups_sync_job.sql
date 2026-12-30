-- =====================================================================
-- V298__wecom_groups_sync_job.sql — 企微客户群清单定时刷新任务 (2026-12-15)
--   * sys_job 新增 wecom-groups-sync: 每 15 分钟全量刷新群内存快照
--     (应用启动时 ApplicationReadyEvent 预热一次, 失败保留旧快照)。
--   * next_fire_time 显式给首个未来时点: 引擎只扫非 NULL 到期行;
--     迁移后到点自动开始调度, 重启后落后超一周期按既有 missed 语义不补跑。
-- =====================================================================

INSERT INTO sys_job (job_key, name, description, cron, params, next_fire_time)
VALUES ('wecom-groups-sync', '企微客户群清单刷新',
        '每 15 分钟全量刷新企微客户群内存快照 (启动预热, 失败保留旧快照)',
        '0 */15 * * * *', '{}'::jsonb, now() + interval '15 minutes');
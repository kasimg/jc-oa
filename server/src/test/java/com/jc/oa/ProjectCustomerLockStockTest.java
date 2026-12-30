package com.jc.oa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 存量项目核对 (ticket 02): 当前记录 + 可追溯历史 (日报 change_log / 历史计价台账快照 /
 * 基地任务日报与量变日志) 判锁; 量变日志建立前当前零量且无证据 → 记缺口, 不造事实.
 */
@Tag("data-safety")
class ProjectCustomerLockStockTest extends ProjectCustomerLockSupport {

    @Test
    @DisplayName("无事实行的存量项目按当前记录与可追溯历史判锁 (日报/手填/历史快照/基地任务与日志)")
    void stockProjectsDetectedFromCurrentRowsAndTraceableHistory() {
        assertDailyStock();
        assertManualDoneStock();
        assertBaseTaskStock();
        String coveredCode = insertProject("PCLS-Z1-" + sfx, "存量零量有日志项目" + sfx, 1, null);
        long coveredTask = insertStockTask(coveredCode, "Z1");
        insertStockDaily(coveredTask, "2026-01-01", 0);
        insertStockLog(coveredTask, "2026-01-01", null, 0);
        assertThat(locked(coveredCode)).as("日志覆盖全生命周期的零量不锁").isFalse();
    }

    private void assertDailyStock() {
        String dailyCode = insertProject("PCLS-D1-" + sfx, "存量日报项目" + sfx, 1, null);
        insertDaily(pidOf(dailyCode), null, "2026-01-01", "{\"quality\":98,\"items\":[]}", "{}");
        assertThat(locked(dailyCode)).isTrue();
        assertThat(lockReasons(dailyCode)).containsExactly("已填报项目日报");
        String blocked = post("/api/project/update", updateBase(dailyCode, "存量日报项目" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0079");

        String delCode = insertProject("PCLS-D2-" + sfx, "存量已删日报项目" + sfx, 0, null);
        insertLog(pidOf(delCode), "删除日报", null, null, null, "删除日报：2026-01-01 日产量 0",
                "2026-09-01 10:00:00");
        assertThat(locked(delCode)).isTrue();
        assertThat(lockReasons(delCode)).containsExactly("已填报项目日报");
    }

    private void assertManualDoneStock() {
        String manualCode = insertProject("PCLS-M1-" + sfx, "存量手填项目" + sfx, 1, null);
        long selfId = insertSelfItem(pidOf(manualCode), "语音转写", "条", "标注");
        jdbc.update("update prj_pricing set done_manual = 5 where id = ?", selfId);
        assertThat(locked(manualCode)).isTrue();
        assertThat(lockReasons(manualCode)).containsExactly("项目手填完成量曾大于零");

        String histCode = insertProject("PCLS-M2-" + sfx, "存量手填历史项目" + sfx, 1, null);
        long histPid = pidOf(histCode);
        insertSelfItem(histPid, "语音转写", "条", "标注");
        jdbc.update("insert into pricing_history (side, entry_kind, project_id, snapshot, dedup_key) "
                + "values ('execution', 'execution_detail', ?, '{\"doneManual\":5}'::jsonb, ?)",
                histPid, "pcl-hist-" + sfx + "-" + histPid);
        assertThat(locked(histCode)).isTrue();
        assertThat(lockReasons(histCode)).containsExactly("项目手填完成量曾大于零");
    }

    private void assertBaseTaskStock() {
        String baseCode = insertProject("PCLS-B1-" + sfx, "存量基地量项目" + sfx, 1, null);
        long baseTask = insertStockTask(baseCode, "B1");
        insertStockDaily(baseTask, "2026-01-01", 5);
        assertThat(locked(baseCode)).isTrue();
        assertThat(lockReasons(baseCode)).containsExactly("基地任务日报完成量曾大于零");

        String logCode = insertProject("PCLS-B2-" + sfx, "存量基地日志项目" + sfx, 1, null);
        long logTask = insertStockTask(logCode, "B2");
        insertStockLog(logTask, "2026-01-01", 0, 5);
        assertThat(locked(logCode)).isTrue();
        assertThat(lockReasons(logCode)).containsExactly("基地任务日报完成量曾大于零");
    }

    @Test
    @DisplayName("迁移重放: 回填存量事实并如实记录量变日志前的证据缺口, 不补造锁定事实")
    void migrationBackfillsFactsAndRecordsEvidenceGapHonestly() throws Exception {
        String dailyCode = insertProject("PCLS-R1-" + sfx, "回填日报项目" + sfx, 1, null);
        insertDaily(pidOf(dailyCode), null, "2026-01-01", "{\"quality\":98,\"items\":[]}", "{}");
        String histCode = insertProject("PCLS-R2-" + sfx, "回填手填历史项目" + sfx, 1, null);
        long histPid = pidOf(histCode);
        insertSelfItem(histPid, "语音转写", "条", "标注");
        jdbc.update("insert into pricing_history (side, entry_kind, project_id, snapshot, dedup_key) "
                + "values ('execution', 'execution_detail', ?, '{\"baseDone\":3}'::jsonb, ?)",
                histPid, "pcl-rhist-" + sfx + "-" + histPid);
        String baseCode = insertProject("PCLS-R3-" + sfx, "回填基地日志项目" + sfx, 1, null);
        long baseTask = insertStockTask(baseCode, "R3");
        insertStockLog(baseTask, "2026-01-01", 2, 0);
        String gapCode = insertProject("PCLS-R4-" + sfx, "回填日志前零量项目" + sfx, 1, null);
        long gapTask = insertStockTask(gapCode, "R4");
        insertStockDaily(gapTask, "2026-01-01", 0);
        String coveredCode = insertProject("PCLS-R5-" + sfx, "回填有日志零量项目" + sfx, 1, null);
        long coveredTask = insertStockTask(coveredCode, "R5");
        insertStockDaily(coveredTask, "2026-01-01", 0);
        insertStockLog(coveredTask, "2026-01-01", null, 0);

        reseedFrom("db/migration/V443__project_customer_lock.sql");

        assertThat(factCount(dailyCode, "daily_report")).isEqualTo(1);
        assertThat(factCount(histCode, "manual_done")).isEqualTo(1);
        assertThat(factCount(baseCode, "base_task_done")).isEqualTo(1);
        assertThat(factCount(gapCode, "base_task_done")).isZero();
        assertThat(gapCount(gapCode, "base_task_daily_pre_log")).as("量变日志前无法还原的范围如实记缺口")
                .isEqualTo(1);
        assertThat(factCount(coveredCode, "base_task_done")).isZero();
        assertThat(gapCount(coveredCode, "base_task_daily_pre_log")).isZero();
        // 缺口不造锁定: 项目仍可换客户
        String moved = post("/api/project/update", updateBase(gapCode, "回填日志前零量项目" + sfx, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
    }

    private long insertStockTask(String projectCode, String tag) {
        String baseCode = "PCLS-" + tag + "-" + sfx;
        jdbc.update("insert into base_info (dept_id, code, name, status) values (null, ?, ?, 1)",
                baseCode, "存量基地" + tag);
        long baseId = jdbc.queryForObject("select id from base_info where code = ?", Long.class, baseCode);
        long pid = pidOf(projectCode);
        jdbc.update("insert into base_task (project_id, base_id, title, status, stage, data_type, unit, deleted) "
                + "values (?, ?, ?, 1, '标注', '语音转写', '条', false)", pid, baseId, "存量任务" + tag);
        return jdbc.queryForObject("select id from base_task where project_id = ? and base_id = ?",
                Long.class, pid, baseId);
    }

    private void insertStockDaily(long taskId, String date, long qty) {
        jdbc.update("insert into base_task_daily (task_id, emp_id, emp_name, report_date, qty, deleted) "
                + "values (?, 880001, '存量成员', ?::date, ?, false)", taskId, date, qty);
    }

    private void insertStockLog(long taskId, String date, Integer oldQty, long newQty) {
        jdbc.update("insert into base_task_daily_log (task_id, emp_id, emp_name, report_date, old_qty, "
                + "new_qty, self_flag, operator_name, created_at) "
                + "values (?, 880001, '存量成员', ?::date, ?, ?, true, '存量', now())",
                taskId, date, oldQty, newQty);
    }


    @Test
    @DisplayName("迁移重放: 台账前手填完成量零值与无法归属的财务历史如实记缺口, 不造锁定事实")
    void migrationRecordsManualPreLedgerAndGlobalFinanceGaps() throws Exception {
        String oldCode = insertProject("PCLG-M1-" + sfx, "台账前手填零值项目" + sfx, 1, null);
        long oldPid = pidOf(oldCode);
        insertSelfItem(oldPid, "语音转写", "条", "标注");
        jdbc.update("update prj_project set created_at = TIMESTAMPTZ '2026-12-01 00:00:00+08' where id = ?",
                oldPid);
        String newCode = insertProject("PCLG-M2-" + sfx, "台账后手填零值项目" + sfx, 1, null);
        insertSelfItem(pidOf(newCode), "语音转写", "条", "标注");

        reseedFrom("db/migration/V446__project_customer_lock_gaps.sql");
        assertThat(factCount(oldCode, "manual_done")).isZero();
        assertThat(gapCount(oldCode, "manual_done_pre_ledger")).isEqualTo(1);
        assertThat(factCount(newCode, "manual_done")).isZero();
        assertThat(gapCount(newCode, "manual_done_pre_ledger")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from prj_customer_lock_gap "
                + "where project_id = 0 and gap_type = 'reim_project_pre_structured'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from prj_customer_lock_gap "
                + "where project_id = 0 and gap_type = 'finance_purged_pre_trail'", Integer.class))
                .isEqualTo(1);
        reseedFrom("db/migration/V446__project_customer_lock_gaps.sql");
        assertThat(gapCount(oldCode, "manual_done_pre_ledger")).isEqualTo(1);
        assertThat(locked(oldCode)).as("缺口不造锁定").isFalse();
        String moved = post("/api/project/update", updateBase(oldCode, "台账前手填零值项目" + sfx, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
    }

    private int factCount(String code, String lockType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock f join prj_project p on p.id = f.project_id "
                + "where p.code = ? and f.lock_type = ?", Integer.class, code, lockType);
    }

    private int gapCount(String code, String gapType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock_gap g "
                + "join prj_project p on p.id = g.project_id where p.code = ? and g.gap_type = ?",
                Integer.class, code, gapType);
    }
}

package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目所属客户永久锁定 (ADR 0014 / ticket 02): 生产事实 (项目日报 / 手填完成量 / 基地任务日报)
 * 首次出现即永久锁定, 删除或归零不解锁; 状态推进、人员/计价/预估/参考价/挂载/建基地任务不锁.
 */
@Tag("data-safety")
class ProjectCustomerLockTest extends ProjectCustomerLockSupport {

    private String createBasic(String name) {
        String json = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return read(json, "$.data.id", String.class);
    }

    @Test
    @DisplayName("项目日报首次保存即锁 (零量/试标中), 换客户被拒且原数据不变; 删除日报仍锁")
    void dailyReportFirstSaveLocksEvenZeroQtyAndDeleteDoesNotUnlock() {
        String code = createBasic("日报锁定项目" + sfx);
        assertThat(locked(code)).isFalse();
        assertThat(lockReasons(code)).isEmpty();
        assertThat(String.valueOf(rowOf(code).get("customerChangeGuide"))).isEmpty();

        String added = post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "items", List.of()));
        assertThat(read(added, "$.code", String.class)).as(added).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly("已填报项目日报");
        assertThat(String.valueOf(rowOf(code).get("customerChangeGuide")))
                .contains("新建项目").contains("原项目");

        int logsBefore = logCount(code);
        String blocked = post("/api/project/update", updateBase(code, "日报锁定项目" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0079");
        assertThat(read(blocked, "$.message", String.class))
                .contains("已填报项目日报").contains("新建项目");
        assertThat(jdbc.queryForObject("select customer_id from prj_project where code = ?",
                Long.class, code)).isEqualTo(Long.valueOf(pool));
        assertThat(logCount(code)).isEqualTo(logsBefore);

        String deleted = post("/api/project/daily-del",
                Map.of("id", code, "dates", List.of("2026-01-01")));
        assertThat(read(deleted, "$.code", String.class)).as(deleted).isEqualTo("OK");
        assertThat((List<?>) rowOf(code).get("daily")).isEmpty();
        assertThat(locked(code)).isTrue();
        assertThat(post("/api/project/update", updateBase(code, "日报锁定项目" + sfx, altCustomer)))
                .satisfies(r -> assertThat(read(r, "$.code", String.class)).isEqualTo("PRJ-0079"));
    }

    @Test
    @DisplayName("项目手填完成量首次正数即锁, 归零不解锁; 新建即填正数也锁")
    void manualDonePositiveLocksAndZeroingDoesNotUnlock() {
        String name = "手填锁定项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        assertThat(locked(code)).isFalse();

        String up = post("/api/project/update", updateFlat(code, name, pool, List.of(
                rowWithId(cpId, "语音转写", "条", null, 10, 100, 1, null,
                        List.of(detailWithId(detailId, stage, "语音转写", "条", 3, 5))))));
        assertThat(read(up, "$.code", String.class)).as(up).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly("项目手填完成量曾大于零");

        String zero = post("/api/project/update", updateFlat(code, name, pool, List.of(
                rowWithId(cpId, "语音转写", "条", null, 10, 100, 1, null,
                        List.of(detailWithId(detailId, stage, "语音转写", "条", 3, 0))))));
        assertThat(read(zero, "$.code", String.class)).as(zero).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        assertThat(post("/api/project/update", updateBase(code, name, altCustomer)))
                .satisfies(r -> assertThat(read(r, "$.code", String.class)).isEqualTo("PRJ-0079"));

        String directName = "建即手填项目" + sfx;
        String direct = createFlat(directName, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 7)))));
        assertThat(read(direct, "$.code", String.class)).as(direct).isEqualTo("OK");
        assertThat(locked(read(direct, "$.data.id", String.class))).isTrue();
    }

    @Test
    @DisplayName("基地任务: 仅建任务/日报历次为零不锁; 首次正数即锁, 归零不解锁")
    void baseTaskDailyZeroDoesNotLockAndPositiveLocksForever() {
        String name = "基地零量项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        long taskId = createBaseTask(code, "语音转写", "条", stage);
        assertThat(locked(code)).as("仅创建基地任务不锁").isFalse();
        long empId = 770001L;
        assertThat(read(baseTaskDaily(taskId, empId, "2026-01-01", 0), "$.code", String.class))
                .as("日报零量放行").isEqualTo("OK");
        assertThat(locked(code)).as("基地任务日报历次为零不锁").isFalse();
        assertThat(lockReasons(code)).isEmpty();

        String moved = post("/api/project/update", updateBase(code, name, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertThat(read(moved, "$.data.customer", String.class)).isEqualTo(altCustomer);

        String pos = baseTaskDaily(taskId, empId, "2026-01-02", 5);
        assertThat(read(pos, "$.code", String.class)).as(pos).isEqualTo("OK");
        assertThat(locked(code)).isTrue();
        assertThat(lockReasons(code)).containsExactly("基地任务日报完成量曾大于零");
        String zeroBody = baseTaskDaily(taskId, empId, "2026-01-02", 0);
        assertThat(read(zeroBody, "$.code", String.class)).as(zeroBody).isEqualTo("OK");
        assertThat(locked(code)).as("归零不解锁").isTrue();
        String blocked = post("/api/project/update", updateBase(code, name, pool));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0079");
    }

    @Test
    @DisplayName("仅人员/计价/预估/参考价/挂载供应商/建任务/推进状态均不锁, 仍可换客户")
    void nonProductionConfigurationAndStatusAdvanceDoNotLock() {
        String name = "仅配置不锁项目" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", "加急", 10, 100, 2, "备注",
                List.of(detail(stage, "语音转写", "条", 5, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        int supId = 8900;
        insertSupplier(supId, "锁定挂载商" + sfx);
        String mounted = post("/api/project/party-add", Map.of("id", code, "sup", String.format("S-%04d", supId),
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条",
                        "stage", stage, "ap", 3))));
        assertThat(read(mounted, "$.code", String.class)).as(mounted).isEqualTo("OK");
        createBaseTask(code, "语音转写", "条", stage);
        String adv = post("/api/project/advance", Map.of("id", code, "detail", "试标通过"));
        assertThat(read(adv, "$.code", String.class)).as(adv).isEqualTo("OK");
        assertThat(locked(code)).as("状态推进不构成锁定事实").isFalse();
        assertThat(lockReasons(code)).isEmpty();
        String moved = post("/api/project/update", updateBase(code, name, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertThat(read(moved, "$.data.customer", String.class)).isEqualTo(altCustomer);
    }

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c join prj_project p on p.id = c.project_id "
                + "where p.code = ?", Integer.class, code);
    }
}

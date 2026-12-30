package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商务退回后重提闭环: 原 BT 批次部分供应商已确认旧版本, 商务退回 version+1 后项目经理重提,
 * 新版本全部供应商须重新确认 (旧版本确认记录不得作用于新价格)。
 */
class SettleBizReturnResetTest extends BizReturnTestSupport {

    private static final String OWNER_USER = "br_reset_owner";
    private static final String OWNER_NAME = "链测·" + OWNER_USER;

    private String owner;

    @BeforeEach
    void seed() {
        insertBizSup(9101, "重提供应商甲", "张三");
        insertBizSup(9102, "重提供应商乙", "李四");
        insertProject(9101, "PRJ-BRST", "重提闭环项目", "管理员", OWNER_NAME);
        insertSupItem(9101, 9101, "语音转写", "条", "");
        insertSupItem(9101, 9102, "语音转写", "条", "");
        owner = roleSession(OWNER_USER, "business", "[\"act:settle.reject\"]");
    }

    @Test
    void returnedBatchResubmitRequiresAllSuppliersReconfirmOnNewVersion() {
        seedApply(9301, "SA-2612-R01", 9101, "重提供应商甲");
        seedApply(9302, "SA-2612-R02", 9102, "重提供应商乙");
        jdbc.update("update settle_apply set batch_code = 'BT-2612-R1' where id in (9301, 9302)");
        insertStep(9301, "供应商确认", 2, "张三", "", "2026-12-01 10:00:00+08");
        Map<String, Object> req = Map.of("reason", "调价退回", "communicatedWithSupplier", true,
                "items", List.of(Map.of("id", "SA-2612-R01")));
        assertThat(code(postAs(owner, "/api/settle/biz-return-batch", req))).isEqualTo("OK");
        assertThat(status(9301)).isEqualTo(6);
        assertThat(version(9301)).isEqualTo(2);

        assertThat(code(post("/api/settle/resubmit", Map.of("id", "SA-2612-R01")))).isEqualTo("OK");
        assertThat(status(9301)).isEqualTo(1);
        assertThat(version(9301)).isEqualTo(2);
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2612-R01")))).isEqualTo("OK");
        assertThat(status(9301)).isEqualTo(2);

        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2612-R01", "who", "张三"))))
                .isEqualTo("OK");
        assertThat(status(9301)).as("旧版本确认不生效, 只确认一家仍停留待供应商确认").isEqualTo(2);
        assertThat(code(post("/api/settle/pass", Map.of("id", "SA-2612-R02", "who", "李四"))))
                .isEqualTo("OK");
        assertThat(status(9301)).isEqualTo(3);
        assertThat(status(9302)).isEqualTo(3);
    }

    private void seedApply(long id, String code, long supId, String supName) {
        insertApply(id, code, supId, supName, 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertLine(id, "语音转写", "条", "10", "40", "400", "0");
    }

    private int status(long id) {
        return jdbc.queryForObject("select status from settle_apply where id = ?", Integer.class, id);
    }

    private int version(long id) {
        return jdbc.queryForObject("select version from settle_apply where id = ?", Integer.class, id);
    }
}

package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.system.sysadmin.service.SysFieldCarrierWriteService;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * sys_field_data 载体写窗口审计列钉 (2026-11-07 载体写窗口刀): upsert 更新支曾复用 selectOne
 * 查出的旧行 updateById, strictUpdateFill 只填 null 字段 → updated_at/updated_by 被原样写回,
 * 「追加附件」审计时间恒停首传。钉: 同一 (biz_object, biz_id) 先后两次 upsert, 换时钟 (OaTime.
 * pinForTest) 换操作人 (OperatorHolder), 断言 updated_* 刷新、created_* 不变。夹具独占
 * biz_object 段自清, 不串同 fork 其他测试类。
 */
class SysFieldCarrierAuditTest extends OaIntegrationTest {

    /** 独占载体段 (非 sysadmin. 前缀, 与权限权威数据/他域载体互不撞名) */
    private static final String BIZ_OBJ = "carrier_audit_probe";
    private static final long BIZ_ID = 99001L;

    @Autowired
    private SysFieldCarrierWriteService carrierWrite;
    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanProbeAndResetContext() {
        jdbc.update("delete from sys_field_data where biz_object = ?", BIZ_OBJ);
        OperatorHolder.clear();
        OaTime.pinForTest(null);
    }

    @Test
    void secondUpsertRefreshesAuditColumnsAndKeepsCreatedOnes() {
        LocalDateTime first = LocalDateTime.parse("2026-11-01T10:00:00");
        LocalDateTime second = LocalDateTime.parse("2026-11-07T18:30:00");

        OperatorHolder.set(421L);
        OaTime.pinForTest(first);
        carrierWrite.upsert(BIZ_OBJ, BIZ_ID, "{\"v\":1}");

        OperatorHolder.set(422L);
        OaTime.pinForTest(second);
        carrierWrite.upsert(BIZ_OBJ, BIZ_ID, "{\"v\":2}");

        Map<String, Object> row = jdbc.queryForMap(
                "select data::text as data, created_by, created_at, updated_by, updated_at"
                        + " from sys_field_data where biz_object = ? and biz_id = ?", BIZ_OBJ, BIZ_ID);
        // 载荷取第二份 (upsert 更新支语义; data::text = jsonb 规范化文本, 冒号后带空格)
        assertThat(row.get("data")).isEqualTo("{\"v\": 2}");
        // created_* 停首传: 人与时钟都是第一手的
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(421L);
        assertThat(((Timestamp) row.get("created_at")).toLocalDateTime()).isEqualTo(first);
        // updated_* 刷新: 人与时钟都是第二手的 (缺陷形态 = updated_at 仍 first / updated_by 仍 421)
        assertThat(((Number) row.get("updated_by")).longValue()).isEqualTo(422L);
        assertThat(((Timestamp) row.get("updated_at")).toLocalDateTime()).isEqualTo(second);
    }
}

package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.system.sysadmin.entity.SysFieldDataEntity;
import com.jc.oa.system.sysadmin.mapper.SysFieldDataRowMapper;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 更新审计填充覆盖写钉 (2026-11-07 总板第 10 行拍板): OaMetaObjectHandler 更新侧曾用 strictUpdateFill
 * (只填空值), 「查出 → 改字段 → updateById」复用旧实体时 updated_at/updated_by 被原样写回, 修改时间/
 * 修改人恒停首写。改覆盖写后经真 mapper 真库钉三件: ① updateById(旧实体) 刷新修改时间与修改人
 * (工作汇报同周期覆盖提交即此形态, 列表「更新时间」随之刷新);
 * ② update(旧实体, wrapper) 同样刷新; ③ 无操作人 (定时任务形态) 修改时间照推进、修改人保留原值
 * 不置空。三件都不动 created_*。探针借 sys_field_data (BaseEntity 六列标准), 独占 biz_object 段
 * 自清, 不串同 fork 其他测试类; 纯函数面防回潮钉在 fast 档 OaMetaObjectHandlerTest。
 */
class UpdateAuditFillTest extends OaIntegrationTest {

    /** 独占探针段 (非 sysadmin. 前缀; 与 SysFieldCarrierAuditTest 的 carrier_audit_probe 互不撞名) */
    private static final String BIZ_OBJ = "audit_fill_probe";
    private static final long BIZ_ID = 99002L;
    private static final long CREATOR = 431L;
    private static final LocalDateTime FIRST = LocalDateTime.parse("2026-11-01T09:00:00");
    private static final LocalDateTime SECOND = LocalDateTime.parse("2026-11-07T18:30:00");

    @Autowired
    private SysFieldDataRowMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanProbeAndResetContext() {
        jdbc.update("delete from sys_field_data where biz_object = ?", BIZ_OBJ);
        OperatorHolder.clear();
        OaTime.pinForTest(null);
    }

    @Test
    void updateByIdOnLoadedRowRefreshesUpdatedColumns() {
        long id = insertProbe();
        OperatorHolder.set(432L);
        OaTime.pinForTest(SECOND);
        SysFieldDataEntity loaded = mapper.selectById(id);
        loaded.setData("{\"v\":2}");
        mapper.updateById(loaded);
        // 缺陷形态 = updated_by 仍 431 / updated_at 仍 FIRST (旧实体自带值被原样写回)
        assertAudit(id, 432L, SECOND);
    }

    @Test
    void updateWithLoadedEntityAndWrapperRefreshesUpdatedColumns() {
        long id = insertProbe();
        OperatorHolder.set(433L);
        OaTime.pinForTest(SECOND);
        SysFieldDataEntity loaded = mapper.selectById(id);
        loaded.setData("{\"v\":3}");
        mapper.update(loaded, Wrappers.<SysFieldDataEntity>lambdaUpdate().eq(SysFieldDataEntity::getId, id));
        assertAudit(id, 433L, SECOND);
    }

    @Test
    void withoutOperatorAdvancesUpdatedAtAndKeepsUpdatedBy() {
        long id = insertProbe();
        OperatorHolder.clear();
        OaTime.pinForTest(SECOND);
        SysFieldDataEntity loaded = mapper.selectById(id);
        loaded.setData("{\"v\":4}");
        mapper.updateById(loaded);
        // 定时任务形态: 无会话不覆盖修改人 (保留首写 431, 不置空), 修改时间照推进
        assertAudit(id, CREATOR, SECOND);
    }

    /** 首写: 操作人 CREATOR @ FIRST 插一行, 插入侧填充落 created_* = updated_* = 首写人/时 */
    private long insertProbe() {
        OperatorHolder.set(CREATOR);
        OaTime.pinForTest(FIRST);
        SysFieldDataEntity row = new SysFieldDataEntity();
        row.setBizObject(BIZ_OBJ);
        row.setBizId(BIZ_ID);
        row.setData("{\"v\":1}");
        mapper.insert(row);
        return row.getId();
    }

    private void assertAudit(long id, long updatedBy, LocalDateTime updatedAt) {
        Map<String, Object> row = jdbc.queryForMap(
                "select created_by, created_at, updated_by, updated_at from sys_field_data where id = ?", id);
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(CREATOR);
        assertThat(((Timestamp) row.get("created_at")).toLocalDateTime()).isEqualTo(FIRST);
        assertThat(((Number) row.get("updated_by")).longValue()).isEqualTo(updatedBy);
        assertThat(((Timestamp) row.get("updated_at")).toLocalDateTime()).isEqualTo(updatedAt);
    }
}

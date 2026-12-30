package com.jc.oa.common.base;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.LocalDateTime;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 更新填充覆盖写防回潮纯单测 (2026-11-07 总板第 10 行拍板, fast 档 check-java.sh 清单):
 * 直接喂 OaMetaObjectHandler 一个「查出来的旧实体」(updated_* 已有值), 不起容器不连库 ——
 * 谁把 updateFill 改回 strictUpdateFill (只填空值), 这里当场红。真 mapper 真库链路
 * (updateById / update(旧实体, wrapper)) 钉在 full 档 UpdateAuditFillTest。
 */
class OaMetaObjectHandlerTest {

    private static final OaMetaObjectHandler HANDLER = new OaMetaObjectHandler();
    private static final long CREATOR = 431L;
    private static final LocalDateTime FIRST = LocalDateTime.parse("2026-11-01T09:00:00");
    private static final LocalDateTime SECOND = LocalDateTime.parse("2026-11-07T18:30:00");

    /** 探针实体: BaseEntity 六列标准, TableInfo 由 MP 反射建 (表名只作缓存键, 不落库) */
    @TableName("audit_fill_probe")
    static class ProbeEntity extends BaseEntity {
    }

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "probe"), ProbeEntity.class);
    }

    @AfterEach
    void resetContext() {
        OperatorHolder.clear();
        OaTime.pinForTest(null);
    }

    @Test
    void updateFillOverwritesLoadedAuditValues() {
        ProbeEntity loaded = loadedRow();
        OperatorHolder.set(432L);
        OaTime.pinForTest(SECOND);
        HANDLER.updateFill(SystemMetaObject.forObject(loaded));
        // 缺陷形态 = 仍 431 / FIRST (只填空值时旧值原样写回)
        assertThat(loaded.getUpdatedBy()).isEqualTo(432L);
        assertThat(loaded.getUpdatedAt()).isEqualTo(SECOND);
        assertThat(loaded.getCreatedBy()).isEqualTo(CREATOR);
        assertThat(loaded.getCreatedAt()).isEqualTo(FIRST);
    }

    @Test
    void updateFillWithoutOperatorKeepsUpdatedBy() {
        ProbeEntity loaded = loadedRow();
        OaTime.pinForTest(SECOND);
        HANDLER.updateFill(SystemMetaObject.forObject(loaded));
        // 定时任务形态: 无会话不动修改人 (不置空), 修改时间照推进
        assertThat(loaded.getUpdatedBy()).isEqualTo(CREATOR);
        assertThat(loaded.getUpdatedAt()).isEqualTo(SECOND);
    }

    /** 「查出来的旧实体」: 审计四列都带首写值 */
    private static ProbeEntity loadedRow() {
        ProbeEntity row = new ProbeEntity();
        row.setId(1L);
        row.setCreatedBy(CREATOR);
        row.setCreatedAt(FIRST);
        row.setUpdatedBy(CREATOR);
        row.setUpdatedAt(FIRST);
        return row;
    }
}

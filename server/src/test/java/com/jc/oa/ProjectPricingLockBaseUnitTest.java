package com.jc.oa;

import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.service.support.ProjectPricingLockSupport;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.DetailLock;
import com.jc.oa.project.service.support.ProjectPricingLockSupport.LockSnapshot;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 03 单源锁定扩展单测: 验证 Ticket 04 (baseTaskDetailIds) 与 Ticket 05 (internalSettleDetailIds)
 * 传入 LockSnapshot 时的业务锁定态与原因判定。
 */
class ProjectPricingLockBaseUnitTest {

    @Test
    void baseTaskDetailIdAndInternalSettleDetailIdLockExecutionDetail() {
        PrjPricingEntity d1 = detail(101L, "标注", "语音转写", "条");
        PrjPricingEntity d2 = detail(102L, "标注", "文本情感", "条");
        PrjPricingEntity d3 = detail(103L, "标注", "视频审核", "条");
        LockSnapshot snapshot = LockSnapshot.load(
                1L,
                List.of(),
                List.of(),
                stubSettleRef(),
                stubSupplierRef(),
                null,
                Set.of(101L),
                Set.of(102L));

        DetailLock taskLock = snapshot.detailLock(d1, "标注");
        assertThat(taskLock.keyLocked()).isTrue();
        assertThat(taskLock.deleteLocked()).isTrue();
        assertThat(taskLock.keyLockReasons()).containsExactly(ProjectPricingLockSupport.REASON_BASE_TASK);

        DetailLock settleLock = snapshot.detailLock(d2, "标注");
        assertThat(settleLock.keyLocked()).isTrue();
        assertThat(settleLock.deleteLocked()).isTrue();
        assertThat(settleLock.keyLockReasons())
                .containsExactly(ProjectPricingLockSupport.REASON_BASE_INTERNAL_SETTLE);

        DetailLock freeLock = snapshot.detailLock(d3, "标注");
        assertThat(freeLock.keyLocked()).isFalse();
        assertThat(freeLock.deleteLocked()).isFalse();
    }

    private static PrjPricingEntity detail(long id, String stage, String type, String unit) {
        PrjPricingEntity e = new PrjPricingEntity();
        e.setId(id);
        e.setProjectId(1L);
        e.setStage(stage);
        e.setDataType(type);
        e.setUnit(unit);
        e.setBaseDone(BigDecimal.ZERO);
        e.setDoneManual(BigDecimal.ZERO);
        return e;
    }

    private static com.jc.oa.project.mapper.PrjSettleRefMapper stubSettleRef() {
        return (com.jc.oa.project.mapper.PrjSettleRefMapper) java.lang.reflect.Proxy.newProxyInstance(
                ProjectPricingLockBaseUnitTest.class.getClassLoader(),
                new Class<?>[]{com.jc.oa.project.mapper.PrjSettleRefMapper.class},
                (proxy, method, args) -> method.getReturnType().equals(boolean.class) ? false : List.of());
    }

    private static com.jc.oa.project.mapper.PrjSupplierRefMapper stubSupplierRef() {
        return (com.jc.oa.project.mapper.PrjSupplierRefMapper) java.lang.reflect.Proxy.newProxyInstance(
                ProjectPricingLockBaseUnitTest.class.getClassLoader(),
                new Class<?>[]{com.jc.oa.project.mapper.PrjSupplierRefMapper.class},
                (proxy, method, args) -> null);
    }
}

package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.common.file.RelPathGuard;
import com.jc.oa.common.permission.PointGate;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地访问范围与功能权限校验器（红线 I-24 外置 Validator）。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingAccessValidator {

    private final PointGate pointGate;

    /** 校验当前账号持有任一所需基地经营功能点 */
    public void requireAnyPoint(String... points) {
        if (!pointGate.holds(points)) {
            throw BaseOperatingErrorCode.POINT_REQUIRED.of();
        }
    }

    /** 支出详情权限：本人提交的 2140 申请单无条件可查付款进度，其余须持基地支出/付款查看点且在当前基地访问范围内 */
    public void requireExpenseDetailAccess(
            BaseOperatingExpenseEntity entity,
            Long actorId,
            Set<Long> allowedBaseIds) {
        boolean isApplicant = actorId != null && Objects.equals(actorId, entity.getApplicantUserId());
        if (isApplicant) {
            return;
        }
        if (!allowedBaseIds.contains(entity.getBaseId())) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        boolean hasPoint = pointGate.holds(
                BaseOperatingConstants.POINT_VIEW,
                BaseOperatingConstants.POINT_EXPENSE,
                BaseOperatingConstants.POINT_PAYMENT);
        if (!hasPoint) {
            throw BaseOperatingErrorCode.POINT_REQUIRED.of();
        }
    }

    /** 校验单基地必选、已启用基地经营核算且在当前账号访问范围内 */
    public long requireBaseAccess(Long baseId, BaseRow target, Set<Long> allowedBaseIds) {
        if (baseId == null) {
            throw BaseOperatingErrorCode.BASE_ID_REQUIRED.of();
        }
        if (target == null || !target.operatingEnabled()) {
            throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
        }
        if (!allowedBaseIds.contains(baseId)) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        return baseId;
    }

    /** 校验目标记录固化的基地归属与当前校验通过的基地一致（null/跨基地一律 BASEOP-1001） */
    public void requireSameBase(long verifiedBaseId, Long recordBaseId) {
        if (recordBaseId == null || recordBaseId != verifiedBaseId) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
    }

    /** 解析并校验请求头/Query 与 Body 中的 baseId 一致（不一致防篡改拒 BASEOP-1001） */
    public Long resolveSingleBaseId(Long queryBaseId, Long bodyBaseId) {
        if (queryBaseId != null && bodyBaseId != null && !queryBaseId.equals(bodyBaseId)) {
            throw BaseOperatingErrorCode.NO_BASE_ACCESS.of();
        }
        return queryBaseId != null ? queryBaseId : bodyBaseId;
    }

    /** 校验基地导出下载路径归属本基地（防总部路径、跨基地路径与 .. 穿越） */
    public void assertBaseScopedExportPath(long verifiedBaseId, String rawPath) {
        RelPathGuard.normalizeDecodedInPrefix(
                rawPath,
                "attendance-export/base-" + verifiedBaseId + "/",
                BaseOperatingErrorCode.NO_BASE_ACCESS);
    }
}

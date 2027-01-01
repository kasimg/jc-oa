package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BasePortalInternalSettleRefMapper;
import com.jc.oa.baseoperating.mapper.BasePortalInternalSettleRefMapper.ApprovedYieldEntryRow;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户内部结算参考完成量聚合服务（08 号工单）：
 * 1) 强制通过 BaseAccessScopeService 校验 baseId 隔离域（绝不放宽空 baseId）；
 * 2) 在 Java 侧按 (projectId, pricingDetailId) 汇总当月审批通过并已入账的基地完成量；
 * 3) 显式标记 personalOverrunExcluded=true，严格区分基地核准量与个人超量值。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePortalInternalSettleService {

    /** 审批通过参考完成量聚合视图 */
    public record ApprovedYieldRefView(
            long projectId,
            long pricingDetailId,
            String ym,
            BigDecimal approvedYieldQty,
            int approvedEntryCount,
            int employeeCount,
            boolean personalOverrunExcluded) {
    }

    private record AggKey(long projectId, long pricingDetailId) {
    }

    private static final class Bucket {
        BigDecimal totalQty = BigDecimal.ZERO;
        int entryCount = 0;
        final Set<Long> userIds = new LinkedHashSet<>();
    }

    private final BaseAccessScopeService accessScope;
    private final BasePortalInternalSettleRefMapper refMapper;

    public List<ApprovedYieldRefView> listApprovedYieldRefs(Long baseId, Long projectId, String ym) {
        accessScope.requireBaseAccess(baseId);
        YearMonth month = requireMonth(ym);
        LocalDate fromDate = month.atDay(1);
        LocalDate toDate = month.atEndOfMonth();

        List<ApprovedYieldEntryRow> entries = refMapper.listApprovedYieldEntries(
                baseId, projectId, fromDate, toDate);
        Map<AggKey, Bucket> buckets = new LinkedHashMap<>();
        for (ApprovedYieldEntryRow row : entries) {
            if (row.pricingDetailId() == null) {
                continue;
            }
            AggKey key = new AggKey(row.projectId(), row.pricingDetailId());
            Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket());
            if (row.yieldQty() != null && row.yieldQty().compareTo(BigDecimal.ZERO) > 0) {
                bucket.totalQty = bucket.totalQty.add(row.yieldQty());
            }
            bucket.entryCount += 1;
            bucket.userIds.add(row.userId());
        }

        List<ApprovedYieldRefView> out = new ArrayList<>();
        String ymText = month.toString();
        for (Map.Entry<AggKey, Bucket> entry : buckets.entrySet()) {
            Bucket bucket = entry.getValue();
            out.add(new ApprovedYieldRefView(
                    entry.getKey().projectId(),
                    entry.getKey().pricingDetailId(),
                    ymText,
                    bucket.totalQty,
                    bucket.entryCount,
                    bucket.userIds.size(),
                    true));
        }
        out.sort(Comparator.comparingLong(ApprovedYieldRefView::projectId)
                .thenComparingLong(ApprovedYieldRefView::pricingDetailId));
        return out;
    }

    private YearMonth requireMonth(String ym) {
        String trimmed = OaTexts.trim(ym);
        if (trimmed.isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_INTERNAL_SETTLE_MONTH_REQUIRED.of();
        }
        try {
            return YearMonth.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.of();
        }
    }
}

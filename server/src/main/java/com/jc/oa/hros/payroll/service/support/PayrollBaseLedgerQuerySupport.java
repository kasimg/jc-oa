package com.jc.oa.hros.payroll.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.PayBatchSummary;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.SealedGroupSummary;
import com.jc.oa.hros.payroll.entity.PayrollGroupMonthEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollZoneEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.SalGroupAttNameRow;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMonthMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地经营台账薪酬聚合支撑（按 zone=2, base_id 三层隔离；仅输出批次/组级人数与合计，严禁暴露逐人工资）。
 */
@Component
@RequiredArgsConstructor
public class PayrollBaseLedgerQuerySupport {

    private record GroupMonthKey(long groupId, int year, int month) {
    }

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollGroupMonthMapper groupMonthMapper;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;

    public BasePayrollLedgerAggView summarize(Set<Long> baseIds, Integer year, Integer month) {
        if (baseIds == null || baseIds.isEmpty()) {
            return new BasePayrollLedgerAggView(List.of(), List.of());
        }
        List<SealedGroupSummary> sealed = new ArrayList<>();
        List<PayBatchSummary> batches = new ArrayList<>();
        for (Long baseId : baseIds) {
            if (baseId == null) {
                continue;
            }
            PayrollZoneHolder.callBase(baseId, () -> {
                sealed.addAll(summarizeSealedForBase(baseId, year, month));
                batches.addAll(summarizePayBatchesForBase(baseId, year, month));
                return null;
            });
        }
        return new BasePayrollLedgerAggView(sealed, batches);
    }

    private List<SealedGroupSummary> summarizeSealedForBase(long baseId, Integer year, Integer month) {
        LambdaQueryWrapper<PayrollMonthlyEntity> mQuery = Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .eq(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.LOCKED.code())
                .orderByDesc(PayrollMonthlyEntity::getStatYear)
                .orderByDesc(PayrollMonthlyEntity::getStatMonth)
                .orderByAsc(PayrollMonthlyEntity::getGroupId);
        if (year != null && month != null) {
            mQuery.eq(PayrollMonthlyEntity::getStatYear, year).eq(PayrollMonthlyEntity::getStatMonth, month);
        }
        List<PayrollMonthlyEntity> locked = monthlyMapper.selectList(
                PayrollZoneSqlSupport.query(mQuery, PayrollMonthlyEntity::getZone));
        if (locked.isEmpty()) {
            return List.of();
        }
        Map<Long, String> groupNames = groupNameMap(baseId);
        Map<GroupMonthKey, PayrollGroupMonthEntity> metaMap = sealMetaMap(year, month);
        Map<GroupMonthKey, List<PayrollMonthlyEntity>> byGroupMonth = locked.stream()
                .filter(r -> r.getGroupId() != null && r.getStatYear() != null && r.getStatMonth() != null)
                .collect(Collectors.groupingBy(
                        r -> new GroupMonthKey(r.getGroupId(), r.getStatYear(), r.getStatMonth()),
                        LinkedHashMap::new, Collectors.toList()));
        List<SealedGroupSummary> out = new ArrayList<>();
        for (Map.Entry<GroupMonthKey, List<PayrollMonthlyEntity>> entry : byGroupMonth.entrySet()) {
            out.add(toSealedSummary(baseId, entry.getKey(), entry.getValue(), groupNames, metaMap));
        }
        return out;
    }

    private static SealedGroupSummary toSealedSummary(
            long baseId,
            GroupMonthKey key,
            List<PayrollMonthlyEntity> rows,
            Map<Long, String> groupNames,
            Map<GroupMonthKey, PayrollGroupMonthEntity> metaMap) {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        for (PayrollMonthlyEntity row : rows) {
            gross = OaMoneyUtils.sum(gross, row.getGrossAmount());
            tax = OaMoneyUtils.sum(tax, row.getTaxAmount());
            net = OaMoneyUtils.sum(net, row.getNetAmount());
        }
        PayrollGroupMonthEntity meta = metaMap.get(key);
        int sealVer = meta != null && meta.getSealVersion() != null ? meta.getSealVersion() : 0;
        String sealedAt = meta != null && meta.getSealedAt() != null
                ? meta.getSealedAt().format(OaTime.DATE_TIME) : OaConstants.EMPTY;
        String sealedBy = meta != null ? OaTexts.text(meta.getSealedByName()) : OaConstants.EMPTY;
        return new SealedGroupSummary(
                baseId, key.groupId(),
                groupNames.getOrDefault(key.groupId(), OaConstants.EMPTY),
                YearMonth.of(key.year(), key.month()).toString(),
                sealVer, sealedAt, sealedBy, rows.size(), gross, tax, net);
    }

    private List<PayBatchSummary> summarizePayBatchesForBase(long baseId, Integer year, Integer month) {
        LambdaQueryWrapper<PayrollPayBatchEntity> bQuery = Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                .orderByDesc(PayrollPayBatchEntity::getStatYear)
                .orderByDesc(PayrollPayBatchEntity::getStatMonth)
                .orderByDesc(PayrollPayBatchEntity::getId);
        if (year != null && month != null) {
            bQuery.eq(PayrollPayBatchEntity::getStatYear, year).eq(PayrollPayBatchEntity::getStatMonth, month);
        }
        List<PayrollPayBatchEntity> batches = payBatchMapper.selectList(
                PayrollZoneSqlSupport.query(bQuery, PayrollPayBatchEntity::getZone));
        if (batches.isEmpty()) {
            return List.of();
        }
        Set<Long> batchIds = batches.stream().map(PayrollPayBatchEntity::getId).collect(Collectors.toSet());
        Map<Long, List<PayrollPayslipEntity>> slipsByBatch = payslipMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                                .in(PayrollPayslipEntity::getBatchId, batchIds), PayrollPayslipEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollPayslipEntity::getBatchId));
        List<PayBatchSummary> out = new ArrayList<>();
        for (PayrollPayBatchEntity batch : batches) {
            out.add(toPayBatchSummary(baseId, batch, slipsByBatch.getOrDefault(batch.getId(), List.of())));
        }
        return out;
    }

    private static PayBatchSummary toPayBatchSummary(
            long baseId, PayrollPayBatchEntity batch, List<PayrollPayslipEntity> slips) {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        for (PayrollPayslipEntity slip : slips) {
            gross = OaMoneyUtils.sum(gross, slip.getGrossAmount());
            tax = OaMoneyUtils.sum(tax, slip.getTaxAmount());
            net = OaMoneyUtils.sum(net, slip.getNetPay());
        }
        int status = batch.getStatus() == null ? 0 : batch.getStatus();
        String ym = YearMonth.of(batch.getStatYear(), batch.getStatMonth()).toString();
        String payDate = batch.getPayDate() == null ? OaConstants.EMPTY : batch.getPayDate().format(OaTime.DATE);
        return new PayBatchSummary(
                batch.getId(), baseId, OaTexts.text(batch.getName()), ym, status,
                PayrollPayBatchStatusEnum.textOf(status), payDate, OaTexts.text(batch.getRemark()),
                slips.size(), gross, tax, net);
    }

    private Map<Long, String> groupNameMap(long baseId) {
        return attendanceRefMapper.attGroupNames(PayrollZoneEnum.BASE.code(), baseId).stream()
                .collect(Collectors.toMap(SalGroupAttNameRow::salGroupId, r -> OaTexts.text(r.name()), (a, b) -> a));
    }

    private Map<GroupMonthKey, PayrollGroupMonthEntity> sealMetaMap(Integer year, Integer month) {
        LambdaQueryWrapper<PayrollGroupMonthEntity> query = Wrappers.<PayrollGroupMonthEntity>lambdaQuery();
        if (year != null && month != null) {
            query.eq(PayrollGroupMonthEntity::getStatYear, year).eq(PayrollGroupMonthEntity::getStatMonth, month);
        }
        return groupMonthMapper.selectList(PayrollZoneSqlSupport.query(query, PayrollGroupMonthEntity::getZone))
                .stream()
                .filter(gm -> gm.getGroupId() != null && gm.getStatYear() != null && gm.getStatMonth() != null)
                .collect(Collectors.toMap(
                        gm -> new GroupMonthKey(gm.getGroupId(), gm.getStatYear(), gm.getStatMonth()),
                        gm -> gm, (a, b) -> b));
    }
}

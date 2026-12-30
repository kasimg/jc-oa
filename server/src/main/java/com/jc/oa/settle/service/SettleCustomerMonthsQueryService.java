package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.dto.SettleCustomerMonthsView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算月份列表读服务 (GET /api/settleCustomerMonths, ticket 03):
 * 服务先判 requireBizViewer (供应商会话不抛异常, 交 ReadGate denyBases 整键不发);
 * 范围最早 = 项目 start_on 月 (缺失取已存最早归属月, 再无则当月; 已存更早、已结算/待结算供应商申请月更早也并入),
 * 最晚 = 当月倒序;
 * 同一归属月多期: exists/entered=true, total=各期之和, periodCount=期数, needsVerify=存在待核实期;
 * 未录入 exists=false (与已保存零元 exists=true,total=0.00 区分)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleCustomerMonthsQueryService {

    private final SettleProjectRefMapper projectMapper;
    private final SettleCustomerPeriodQueryService periodQuery;
    private final SettleCustomerCycleQuery cycleQuery;
    private final SettleCustomerValidator validator;
    private final SettleBizApproveGate bizGate;
    private final RoleViewSource roleViews;
    private final SettleQueryService queryService;

    /** 月份列表: 已存月 exists=true + 各期合计 + updatedAt; 未存 false/0/"" */
    public SettleCustomerMonthsView months(String projectCode) {
        if (supplierSession()) {
            return placeholder(projectCode);
        }
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(projectCode);
        bizGate.requireBizViewer(project.pid());
        Map<String, List<SettleCustomerEntity>> byPeriod = headersOf(project.pid());
        List<SettleApplyEntity> applies = queryService.applyRows();
        Map<String, BigDecimal> settledByMonth = payableByMonth(applies, project.pid(), true);
        Map<String, BigDecimal> pendingByMonth = payableByMonth(applies, project.pid(), false);
        SettleCustomerCycleView cycle = cycleQuery.viewOf(project);
        YearMonth current = YearMonth.from(OaTime.today());
        List<String> knownMonths = new ArrayList<>(byPeriod.keySet());
        knownMonths.addAll(settledByMonth.keySet());
        knownMonths.addAll(pendingByMonth.keySet());
        YearMonth earliest = earliestMonth(project.startMonth(), knownMonths, current);
        List<SettleCustomerMonthsView.MonthRow> months = new ArrayList<>();
        for (YearMonth m = current; !m.isBefore(earliest); m = m.minusMonths(1)) {
            String key = m.toString();
            months.add(rowOf(key, byPeriod.getOrDefault(key, List.of()),
                    applyStateOf(applies, project.pid(), key),
                    settledByMonth.getOrDefault(key, BigDecimal.ZERO),
                    pendingByMonth.getOrDefault(key, BigDecimal.ZERO), cycle));
        }
        BigDecimal customerTotal = customerTotalOf(byPeriod);
        BigDecimal supplierPayable = sum(settledByMonth);
        BigDecimal pendingTotal = sum(pendingByMonth);
        return new SettleCustomerMonthsView(project.pcode(), OaTexts.text(project.pname()),
                SettleMapping.moneyOut(customerTotal), SettleMapping.moneyOut(supplierPayable),
                SettleMapping.moneyOut(pendingTotal),
                SettleMapping.moneyOut(customerTotal.subtract(supplierPayable)), cycle, months);
    }

    private static BigDecimal sum(Map<String, BigDecimal> byMonth) {
        return byMonth.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 项目申请按结算周期月汇总: settled=true 仅已结算; false 待供应商确认/审批中单列; 草稿/已回退不计 */
    private Map<String, BigDecimal> payableByMonth(List<SettleApplyEntity> applies, Long projectId,
            boolean settled) {
        List<SettleApplyEntity> relevant = applies.stream()
                .filter(row -> projectId.equals(row.getProjectId())
                        && (settled ? SettlePayableSupport.settledApply(row)
                        : SettlePayableSupport.pendingApply(row)))
                .toList();
        if (relevant.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = relevant.stream().map(SettleApplyEntity::getId).toList();
        Map<Long, List<SettleApplyLineEntity>> byApply = new LinkedHashMap<>();
        for (SettleApplyLineEntity line : queryService.linesOfApplies(ids)) {
            byApply.computeIfAbsent(line.getApplyId(), key -> new ArrayList<>()).add(line);
        }
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (SettleApplyEntity apply : relevant) {
            BigDecimal amount = SettlePayableSupport.applyTotal(apply,
                    byApply.getOrDefault(apply.getId(), List.of()));
            out.merge(OaTexts.text(apply.getPeriod()), amount, BigDecimal::add);
        }
        return out;
    }

    /** 项目累计客户结算 = 全部已存结算期 amount_total 之和 */
    private static BigDecimal customerTotalOf(Map<String, List<SettleCustomerEntity>> byPeriod) {
        BigDecimal total = BigDecimal.ZERO;
        for (List<SettleCustomerEntity> headers : byPeriod.values()) {
            for (SettleCustomerEntity row : headers) {
                total = total.add(OaTexts.nvl(row.getAmountTotal()));
            }
        }
        return total;
    }

    /** 该月执行侧申请状态: null=无/仅草稿; 状态词=批内一致; ""=批内不一致 */
    private static String applyStateOf(List<SettleApplyEntity> applies, Long projectId, String month) {
        List<SettleApplyEntity> batch = SettleCustomerQueryService.latestMonthBatch(applies, projectId, month);
        return batch.isEmpty() ? null : SettleCustomerQueryService.batchStateOf(batch);
    }

    private boolean supplierSession() {
        RoleView role = roleViews.current();
        return role != null && role.supplierSession();
    }

    /** 项目已存结算期按归属月分组 (同月多期全部保留) */
    private Map<String, List<SettleCustomerEntity>> headersOf(Long projectId) {
        Map<String, List<SettleCustomerEntity>> out = new LinkedHashMap<>();
        for (SettleCustomerEntity row : periodQuery.allHeaders(projectId)) {
            if (OaTexts.hasText(row.getPeriod())) {
                out.computeIfAbsent(row.getPeriod(), k -> new ArrayList<>()).add(row);
            }
        }
        return out;
    }

    private static SettleCustomerMonthsView.MonthRow rowOf(String month,
            List<SettleCustomerEntity> headers, String applyState, BigDecimal supplierPayable,
            BigDecimal pendingTotal, SettleCustomerCycleView cycle) {
        if (headers.isEmpty()) {
            String[] preview = SettleCustomerPeriodMapping.cyclePeriod(cycle.type(),
                    cycle.startDay(), cycle.endDay(), month);
            return new SettleCustomerMonthsView.MonthRow(month, false, false,
                    SettleMapping.moneyOut(BigDecimal.ZERO), EMPTY, applyState, 0, false,
                    preview == null ? EMPTY : preview[0], preview == null ? EMPTY : preview[1],
                    SettleMapping.moneyOut(supplierPayable), SettleMapping.moneyOut(pendingTotal),
                    null);
        }
        BigDecimal total = BigDecimal.ZERO;
        LocalDateTime latest = null;
        boolean needsVerify = false;
        String startOn = EMPTY;
        String endOn = EMPTY;
        for (SettleCustomerEntity row : headers) {
            total = total.add(OaTexts.nvl(row.getAmountTotal()));
            if (row.getUpdatedAt() != null && (latest == null || row.getUpdatedAt().isAfter(latest))) {
                latest = row.getUpdatedAt();
            }
            needsVerify |= !SettleCustomerPeriodMapping.pendingVerify(row).isEmpty();
            startOn = earlierDate(startOn, row.getStartOn());
            endOn = laterDate(endOn, row.getEndOn());
        }
        return new SettleCustomerMonthsView.MonthRow(month, true, true,
                SettleMapping.moneyOut(total), SettleMapping.minute(latest), applyState,
                headers.size(), needsVerify, startOn, endOn,
                SettleMapping.moneyOut(supplierPayable), SettleMapping.moneyOut(pendingTotal),
                SettleMapping.moneyOut(total.subtract(supplierPayable)));
    }

    private static String earlierDate(String current, java.time.LocalDate next) {
        if (next == null) {
            return current;
        }
        String value = next.toString();
        return current.isEmpty() || value.compareTo(current) < 0 ? value : current;
    }

    private static String laterDate(String current, java.time.LocalDate next) {
        if (next == null) {
            return current;
        }
        String value = next.toString();
        return value.compareTo(current) > 0 ? value : current;
    }

    /** 最早月 = min(当月, 项目开始月, 已存归属月最早) */
    private static YearMonth earliestMonth(String startMonth, Iterable<String> storedPeriods,
            YearMonth current) {
        YearMonth earliest = current;
        YearMonth start = parseMonth(startMonth);
        if (start != null && start.isBefore(earliest)) {
            earliest = start;
        }
        for (String period : storedPeriods) {
            YearMonth stored = parseMonth(period);
            if (stored != null && stored.isBefore(earliest)) {
                earliest = stored;
            }
        }
        return earliest;
    }

    private static YearMonth parseMonth(String value) {
        String raw = OaTexts.trim(OaTexts.text(value));
        if (!raw.matches(SettleConstants.RE_CUSTOMER_MONTH)) {
            return null;
        }
        return YearMonth.parse(raw);
    }

    private static SettleCustomerMonthsView placeholder(String project) {
        return new SettleCustomerMonthsView(OaTexts.text(project), EMPTY,
                SettleMapping.moneyOut(BigDecimal.ZERO), SettleMapping.moneyOut(BigDecimal.ZERO),
                SettleMapping.moneyOut(BigDecimal.ZERO), SettleMapping.moneyOut(BigDecimal.ZERO),
                SettleCustomerCycleQuery.defaultView(project, EMPTY), List.of());
    }
}

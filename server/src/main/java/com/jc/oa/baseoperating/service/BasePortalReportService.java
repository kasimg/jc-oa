package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BasePortalReportReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalReportReadMapper.ClaimedTaskRow;
import com.jc.oa.baseoperating.mapper.BasePortalReportReadMapper.YieldReportRawRow;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 基地门户 05 号工单只读统计聚合服务：
 * - 强制 (zone=2, base_id) 硬隔离
 * - 严格按三类角色裁剪数据域（普通员工仅本人 / 任务负责人仅名下 / 基地负责人与总部全基地）
 * - 严格隐私裁剪：员工视角绝不下发他人绩效金额；Top N 排行仅返回产量；基地看板绝不下发基本工资与实发工资
 * - 仅审批通过（approved）计入正式产量与绩效金额
 */
@Service
@RequiredArgsConstructor
public class BasePortalReportService {

    private final BaseAccessScopeService scopeService;
    private final BasePortalContextService contextService;
    private final BasePortalReportReadMapper readMapper;

    /** 报表行视图（不包含任何基本工资/实发工资字段） */
    public record YieldReportView(long id, long baseId, long userId, String userName,
            long projectId, String projectCode, String projectName,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            String entryDate, BigDecimal hours, BigDecimal yieldQty,
            BigDecimal perfAmount, String approvalStatus) {
    }

    /** 排行条目（严格仅含产量与名次，绝不含绩效金额/工资） */
    public record TopRankView(int rank, long userId, String userName,
            BigDecimal approvedYield, String unit) {
    }

    /** 员工主页载荷 */
    public record EmployeeHomeView(List<YieldReportView> records,
            List<YieldReportView> peerYieldRecords,
            List<ClaimedTaskRow> claimedTasks,
            List<TopRankView> topRankings) {
    }

    /** 按基地绩效规则计算单条记录绩效金额：零产量=0，有产量=basePerf + max(0, qty-floorQty) * overUnitPrice */
    static BigDecimal calcPerfAmount(BigDecimal yieldQty, BigDecimal floorQty,
            BigDecimal basePerf, BigDecimal overUnitPrice) {
        if (yieldQty == null || yieldQty.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal floor = floorQty == null ? BigDecimal.ZERO : floorQty;
        BigDecimal base = basePerf == null ? BigDecimal.ZERO : basePerf;
        BigDecimal overPrice = overUnitPrice == null ? BigDecimal.ZERO : overUnitPrice;
        BigDecimal excess = yieldQty.subtract(floor);
        if (excess.compareTo(BigDecimal.ZERO) < 0) {
            excess = BigDecimal.ZERO;
        }
        return base.add(excess.multiply(overPrice)).setScale(2, RoundingMode.HALF_UP);
    }

    private String currentPortalRole(Long baseId) {
        BasePortalContextService.BasePortalContextView ctx = contextService.context(baseId);
        return ctx == null ? BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE : ctx.portalRole();
    }

    private static boolean isManagerOrHq(String role) {
        return BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(role)
                || BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(role);
    }

    private static boolean isLeadOrAbove(String role) {
        return BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER.equals(role) || isManagerOrHq(role);
    }

    private void requireValidBase(Long baseId) {
        if (baseId == null || baseId <= 0) {
            throw BaseOperatingErrorCode.PORTAL_REPORT_BASE_REQUIRED.of();
        }
        scopeService.requireBaseAccess(baseId);
    }

    private static LocalDate[] parseMonthRange(String ym) {
        YearMonth target;
        if (ym == null || ym.isBlank()) {
            target = YearMonth.now();
        } else {
            try {
                target = YearMonth.parse(ym.trim());
            } catch (Exception ex) {
                throw BaseOperatingErrorCode.PORTAL_REPORT_RANGE_INVALID.of();
            }
        }
        return new LocalDate[] { target.atDay(1), target.atEndOfMonth() };
    }

    private static LocalDate[] parseDateRange(String startStr, String endStr) {
        LocalDate[] fallback = parseMonthRange(null);
        LocalDate start = fallback[0];
        LocalDate end = fallback[1];
        try {
            if (startStr != null && !startStr.isBlank()) {
                start = LocalDate.parse(startStr.trim());
            }
            if (endStr != null && !endStr.isBlank()) {
                end = LocalDate.parse(endStr.trim());
            }
        } catch (Exception ex) {
            throw BaseOperatingErrorCode.PORTAL_REPORT_RANGE_INVALID.of();
        }
        if (end.isBefore(start)) {
            throw BaseOperatingErrorCode.PORTAL_REPORT_RANGE_INVALID.of();
        }
        return new LocalDate[] { start, end };
    }

    private static YieldReportView toView(YieldReportRawRow r, boolean includePerfAmount) {
        BigDecimal perf = includePerfAmount
                ? calcPerfAmount(r.yieldQty(), r.floorQty(), r.basePerf(), r.overUnitPrice())
                : null;
        return new YieldReportView(
                r.id(),
                r.baseId(),
                r.userId(),
                r.userName(),
                r.projectId(),
                r.projectCode(),
                r.projectName(),
                r.pricingDetailId(),
                r.pricingDetailLabel(),
                r.unit(),
                r.taskId(),
                r.taskTitle(),
                r.ownerUserId(),
                r.ownerName(),
                r.entryDate() == null ? "" : r.entryDate().toString(),
                r.hours() == null ? BigDecimal.ZERO : r.hours(),
                r.yieldQty() == null ? BigDecimal.ZERO : r.yieldQty(),
                perf,
                r.approvalStatus());
    }

    /** 过滤公共可选条件 */
    private static boolean matchesFilters(YieldReportRawRow r, Long projectId, String status, String kw) {
        if (projectId != null && r.projectId() != projectId) {
            return false;
        }
        if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)
                && !status.equalsIgnoreCase(r.approvalStatus())) {
            return false;
        }
        if (kw != null && !kw.isBlank()) {
            String needle = kw.trim().toLowerCase();
            String hay = String.join(" ",
                    safe(r.userName()),
                    safe(r.projectCode()),
                    safe(r.projectName()),
                    safe(r.pricingDetailLabel()),
                    safe(r.taskTitle()),
                    safe(r.ownerName())).toLowerCase();
            return hay.contains(needle);
        }
        return true;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    /** 产量与绩效台账（全员可访问，按角色裁剪数据域与他人绩效金额） */
    public List<YieldReportView> getPerfLedger(Long baseId, String startDate, String endDate,
            Long projectId, String status, String kw) {
        requireValidBase(baseId);
        LocalDate[] range = parseDateRange(startDate, endDate);
        String role = currentPortalRole(baseId);
        long me = ActorUtils.require().userId();
        List<YieldReportRawRow> raw = readMapper.listByBaseAndRange(baseId, range[0], range[1]);

        List<YieldReportView> out = new ArrayList<>();
        for (YieldReportRawRow r : raw) {
            if (!matchesFilters(r, projectId, status, kw)) {
                continue;
            }
            if (isManagerOrHq(role)) {
                out.add(toView(r, true));
            } else if (BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER.equals(role)) {
                if (r.ownerUserId() != null && r.ownerUserId() == me) {
                    out.add(toView(r, true));
                }
            } else {
                // 普通员工仅可见本人记录与本人绩效金额
                if (r.userId() == me) {
                    out.add(toView(r, true));
                }
            }
        }
        return out;
    }

    /** 完成量月报（仅任务负责人及以上角色可见） */
    public List<YieldReportView> getYieldMonthly(Long baseId, String ym,
            Long projectId, String status, String kw) {
        requireValidBase(baseId);
        String role = currentPortalRole(baseId);
        if (!isLeadOrAbove(role)) {
            throw BaseOperatingErrorCode.PORTAL_REPORT_FORBIDDEN.of();
        }
        LocalDate[] range = parseMonthRange(ym);
        long me = ActorUtils.require().userId();
        List<YieldReportRawRow> raw = readMapper.listByBaseAndRange(baseId, range[0], range[1]);

        List<YieldReportView> out = new ArrayList<>();
        for (YieldReportRawRow r : raw) {
            if (!matchesFilters(r, projectId, status, kw)) {
                continue;
            }
            if (isManagerOrHq(role) || (r.ownerUserId() != null && r.ownerUserId() == me)) {
                out.add(toView(r, true));
            }
        }
        return out;
    }

    /** 员工中心主页（本人绩效 + 同计价他人产量脱敏视图 + Top N 纯产量排行 + 已领取任务） */
    public EmployeeHomeView getEmployeeHome(Long baseId, String ym, Integer topN) {
        requireValidBase(baseId);
        LocalDate[] range = parseMonthRange(ym);
        long me = ActorUtils.require().userId();
        int limit = (topN != null && (topN == 3 || topN == 5 || topN == 10)) ? topN : 5;
        List<YieldReportRawRow> raw = readMapper.listByBaseAndRange(baseId, range[0], range[1]);
        List<YieldReportView> myRecords = new ArrayList<>();
        List<YieldReportView> peerYieldOnly = new ArrayList<>();
        for (YieldReportRawRow r : raw) {
            if (r.userId() == me) {
                myRecords.add(toView(r, true));
            } else {
                peerYieldOnly.add(toView(r, false));
            }
        }
        List<TopRankView> ranks = buildTopRankings(raw, limit);
        return new EmployeeHomeView(myRecords, peerYieldOnly, readMapper.listClaimedTasksByUser(baseId, me), ranks);
    }

    private static List<TopRankView> buildTopRankings(List<YieldReportRawRow> raw, int limit) {
        Map<Long, BigDecimal> yieldByUser = new LinkedHashMap<>();
        Map<Long, String> nameByUser = new LinkedHashMap<>();
        Map<Long, String> unitByUser = new LinkedHashMap<>();
        for (YieldReportRawRow r : raw) {
            if ("approved".equalsIgnoreCase(r.approvalStatus())) {
                BigDecimal q = r.yieldQty() == null ? BigDecimal.ZERO : r.yieldQty();
                yieldByUser.merge(r.userId(), q, BigDecimal::add);
                nameByUser.putIfAbsent(r.userId(), r.userName());
                unitByUser.putIfAbsent(r.userId(), r.unit());
            }
        }
        List<Map.Entry<Long, BigDecimal>> sorted = new ArrayList<>(yieldByUser.entrySet());
        sorted.sort(Map.Entry.<Long, BigDecimal>comparingByValue(Comparator.reverseOrder()));
        List<TopRankView> ranks = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, sorted.size()); i++) {
            long uid = sorted.get(i).getKey();
            ranks.add(new TopRankView(i + 1, uid, nameByUser.getOrDefault(uid, ""),
                    sorted.get(i).getValue().setScale(2, RoundingMode.HALF_UP), unitByUser.getOrDefault(uid, "")));
        }
        return ranks;
    }

    /** 基地看板（仅任务负责人及以上角色可见，严禁下发基本工资与实发工资） */
    public List<YieldReportView> getDashboard(Long baseId, String ym, Long projectId) {
        requireValidBase(baseId);
        String role = currentPortalRole(baseId);
        if (!isLeadOrAbove(role)) {
            throw BaseOperatingErrorCode.PORTAL_DASHBOARD_FORBIDDEN.of();
        }
        LocalDate[] range = parseMonthRange(ym);
        long me = ActorUtils.require().userId();
        List<YieldReportRawRow> raw = readMapper.listByBaseAndRange(baseId, range[0], range[1]);

        List<YieldReportView> out = new ArrayList<>();
        for (YieldReportRawRow r : raw) {
            if (!matchesFilters(r, projectId, null, null)) {
                continue;
            }
            if (isManagerOrHq(role) || (r.ownerUserId() != null && r.ownerUserId() == me)) {
                out.add(toView(r, true));
            }
        }
        return out;
    }
}

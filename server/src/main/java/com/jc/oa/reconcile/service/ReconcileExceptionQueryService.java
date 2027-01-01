package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.mapping.TrailMapping;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.ReconcileExceptionConstants;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.dto.ReconcileExceptionView;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapping.ReconcileExceptionMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 跨月对账异常与待办中心读服务 (ticket 10): 独立于月份筛选, 历史未处理待办/未解决异常与
 * 处理记录跨月可找回; 待办/异常分类, 逐票差异联动核对状态与处理进度, 已开票未回款按约定回款日
 * 当天待办/次日逾期, 累计超支按项目累计供应商实付与累计客户结算识别; 服务内按角色裁客户侧/
 * 商务负责项目范围, 详情附带项目统一业务时间线 (留痕读侧已按角色裁行脱敏)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ReconcileExceptionQueryService {

    private final ReconcileExceptionSource source;
    private final ReconcileExceptionValidator validator;
    private final ReconcileDiffQueryService diffQuery;
    private final ReconcileRefMapper refMapper;
    private final BizTrailQueryService trailQuery;
    private final ProjectRowsSource projectRows;
    private final PointGate pointGate;

    /** 异常/待办列表: month 仅校验格式不裁历史事项; asOf 缺省当天; 无约定回款日不推算逾期 */
    public List<ReconcileExceptionView> rows(String kindRaw, String categoryRaw, String projectRaw,
            String checkRaw, String progressRaw, String onlyOpenRaw, String monthRaw,
            String asOfRaw, RoleView role) {
        LocalDate asOf = validator.asOf(asOfRaw);
        validator.month(monthRaw);
        Filters f = new Filters(validator.kind(kindRaw), validator.category(categoryRaw),
                validator.clean(projectRaw), validator.clean(checkRaw), validator.clean(progressRaw),
                validator.onlyOpen(onlyOpenRaw));
        if (role == null || role.supplierSession()) {
            return List.of();
        }
        ReconcileExceptionSource.Snapshot snap = source.load();
        List<ReconInvoiceDiffView> diffs = diffQuery.rows(null, f.project().isEmpty() ? null
                : f.project(), null, null, role);
        List<ReconcileExceptionView> all = collect(diffs, snap, asOf);
        boolean customerVisible = role.money();
        Set<String> visible = visibleProjects(role);
        List<ReconcileExceptionView> out = new ArrayList<>();
        for (ReconcileExceptionView row : all) {
            ReconcileExceptionView scoped = scopeRow(row, visible, f.project());
            if (scoped != null && matches(scoped, f, customerVisible)) {
                out.add(scoped);
            }
        }
        out.sort(ROW_ORDER);
        return out;
    }

    private List<ReconcileExceptionView> collect(List<ReconInvoiceDiffView> diffs,
            ReconcileExceptionSource.Snapshot snap, LocalDate asOf) {
        List<ReconcileExceptionView> all = new ArrayList<>();
        all.addAll(ReconcileExceptionInvoiceSupport.pendingLinks(diffs));
        all.addAll(ReconcileExceptionInvoiceSupport.diffs(diffs));
        all.addAll(ReconcileExceptionInvoiceSupport.receiptDiffs(snap));
        all.addAll(ReconcileExceptionInvoiceSupport.uninvoiced(snap));
        all.addAll(ReconcileExceptionInvoiceSupport.unpaid(snap, asOf));
        all.addAll(ReconcileExceptionSupplierSupport.unbilled(snap));
        all.addAll(ReconcileExceptionSupplierSupport.billUnpaid(snap));
        all.addAll(ReconcileExceptionSupplierSupport.overspend(snap));
        return all;
    }

    /** 当前角色项目范围: 商务基线恒按商务负责项目; 持 act:project.tab.all 返回 null; 否则按项目页签权限点裁行 (ADR 0028) */
    private Set<String> visibleProjects(RoleView role) {
        if (ReconcileConstants.BASE_BUSINESS.equals(role.base())) {
            return Set.copyOf(refMapper.projectCodesByBizOwner(OaTexts.text(role.nickname())));
        }
        if (pointGate.holds(ProjectTabScopeRules.TAB_ALL)) {
            return null;
        }
        return Set.copyOf(ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                OaTexts.text(role.nickname()), pointGate.heldPoints()));
    }

    /** 行项目集裁到角色可见项目; 多项目单据只保留可见项目编号, 全不可见返回 null */
    private static ReconcileExceptionView scopeRow(ReconcileExceptionView row, Set<String> visible,
            String projectFilter) {
        List<String> codes = visibleCodes(row, visible);
        if (codes == null) {
            return null;
        }
        String proj = OaTexts.text(row.proj());
        if (!projectFilter.isEmpty() && !projectFilter.equals(proj)
                && !codes.contains(projectFilter)) {
            return null;
        }
        List<String> raw = row.projectCodes() == null ? List.of() : row.projectCodes();
        return codes.equals(raw) ? row : ReconcileExceptionMapping.withProjectCodes(row, codes);
    }

    private static List<String> visibleCodes(ReconcileExceptionView row, Set<String> visible) {
        String proj = OaTexts.text(row.proj());
        List<String> raw = row.projectCodes() == null ? List.of() : row.projectCodes();
        return visible == null ? unscopedCodes(proj, raw) : scopedCodes(proj, raw, visible);
    }

    private static List<String> scopedCodes(String proj, List<String> raw, Set<String> visible) {
        if (!proj.isEmpty() && !visible.contains(proj)) {
            return null;
        }
        List<String> out = new ArrayList<>();
        if (!proj.isEmpty()) {
            out.add(proj);
        }
        for (String code : raw) {
            if (visible.contains(code) && !out.contains(code)) {
                out.add(code);
            }
        }
        return out.isEmpty() ? null : out;
    }

    private static List<String> unscopedCodes(String proj, List<String> raw) {
        return raw.isEmpty() && !proj.isEmpty() ? List.of(proj) : raw;
    }

    private static boolean matches(ReconcileExceptionView row, Filters f, boolean customerVisible) {
        if (!customerVisible && ReconcileExceptionConstants.customerSide(row.category())) {
            return false;
        }
        return stateMatches(row, f);
    }

    private static boolean stateMatches(ReconcileExceptionView row, Filters f) {
        return filterMatch(f.kind(), row.kind()) && filterMatch(f.category(), row.category())
                && filterMatch(f.check(), row.checkStatus())
                && filterMatch(f.progress(), row.progressStatus())
                && (!f.onlyOpen() || row.open());
    }

    private static boolean filterMatch(String filter, String value) {
        return filter.isEmpty() || filter.equals(value);
    }

    /** 异常详情: 返回单行并附带项目统一业务时间线; 不存在或越出角色范围返回空 */
    public List<ReconcileExceptionView> detail(String keyRaw, String monthRaw, String asOfRaw,
            RoleView role) {
        String key = validator.clean(keyRaw);
        if (key.isEmpty()) {
            return List.of();
        }
        List<ReconcileExceptionView> rows = rows(null, null, null, null, null, null, monthRaw,
                asOfRaw, role);
        ReconcileExceptionView hit = rows.stream().filter(r -> key.equals(r.key())).findFirst()
                .orElse(null);
        if (hit == null) {
            return List.of();
        }
        return List.of(ReconcileExceptionMapping.withTimeline(hit, timelineOf(hit, role)));
    }

    private List<TimelineRowView> timelineOf(ReconcileExceptionView row, RoleView role) {
        Set<String> visible = visibleProjects(role);
        List<String> codes = row.proj().isEmpty() ? row.projectCodes() : List.of(row.proj());
        Map<String, TimelineRowView> merged = new LinkedHashMap<>();
        for (String code : codes) {
            if (!OaTexts.hasText(code) || visible != null && !visible.contains(code)) {
                continue;
            }
            TimelineQuery query = TimelineQuery.of(code, null, null, null, null, null, null);
            for (TimelineRowView item : trailQuery.timeline(query, role)) {
                TimelineRowView scoped = restrictTimeline(item, visible);
                if (scoped != null) {
                    merged.putIfAbsent(OaTexts.text(scoped.id()), scoped);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static TimelineRowView restrictTimeline(TimelineRowView item, Set<String> visible) {
        if (visible == null) {
            return item;
        }
        String proj = OaTexts.text(item.projectCode());
        if (!proj.isEmpty() && !visible.contains(proj)) {
            return null;
        }
        List<String> raw = item.projectCodes() == null ? List.of() : item.projectCodes();
        List<String> codes = visibleTimelineCodes(proj, raw, visible);
        if (codes.isEmpty()) {
            return null;
        }
        return codes.equals(raw) ? item : TrailMapping.withProjectCodes(item, codes);
    }

    private static List<String> visibleTimelineCodes(String proj, List<String> raw,
            Set<String> visible) {
        List<String> codes = new ArrayList<>();
        if (!proj.isEmpty()) {
            codes.add(proj);
        }
        for (String code : raw) {
            if (visible.contains(code) && !codes.contains(code)) {
                codes.add(code);
            }
        }
        return codes;
    }

    private static final Comparator<ReconcileExceptionView> ROW_ORDER = Comparator
            .comparingInt((ReconcileExceptionView r) -> kindOrder(r.kind()))
            .thenComparingInt(r -> ReconcileExceptionConstants.categoryOrder(r.category()))
            .thenComparing(r -> OaTexts.text(r.proj()))
            .thenComparing(r -> OaTexts.text(r.docNo()))
            .thenComparing(r -> OaTexts.text(r.key()));

    private static int kindOrder(String kind) {
        return ReconcileExceptionConstants.KIND_EXCEPTION.equals(kind) ? 0 : 1;
    }

    private record Filters(String kind, String category, String project, String check,
            String progress, boolean onlyOpen) {
    }
}

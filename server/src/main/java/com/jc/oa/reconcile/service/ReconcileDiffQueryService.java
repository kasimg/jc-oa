package com.jc.oa.reconcile.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.ReconcileErrorCode;
import com.jc.oa.reconcile.dto.ReconDiffEventView;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.dto.ReconSnapshotView;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEventEntity;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffEventMapper;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.LinkSettleRef;
import com.jc.oa.reconcile.mapping.ReconcileDiffMapping;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 逐票结算开票差异读服务 (GET /api/reconInvoiceDiffs, ticket 07):
 * 销项发票逐个组装当前核对状态 (已入册行按库内状态, 未入册发票按实时计算派生, 不写库);
 * 附带历次确认快照 (来自 biz_trail_record, 经时间线读侧按角色脱敏) 与处理历史事件。
 * 仅金额基线角色可见 (非金额/供应商会话返回空或整键不发, 由 ReadGate 再按项目范围裁行)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ReconcileDiffQueryService {

    private final ReconcileRefMapper refMapper;
    private final ReconInvoiceDiffMapper diffMapper;
    private final ReconInvoiceDiffEventMapper eventMapper;
    private final BizTrailQueryService trailQuery;

    /** 逐票差异行集: 按发票 id/票号、项目编号、核对状态、异常进度筛选 */
    public List<ReconInvoiceDiffView> rows(String invoice, String project, String checkStatus,
            String progressStatus, RoleView role) {
        if (!visibleTo(role)) {
            return List.of();
        }
        String invFilter = OaTexts.trim(invoice);
        String projFilter = OaTexts.trim(project);
        String checkFilter = OaTexts.trim(checkStatus);
        String progFilter = OaTexts.trim(progressStatus);
        Set<String> owned = ownedProjects(role);
        List<InvoiceRef> invoices = filteredInvoices(invFilter, projFilter, owned);
        if (invoices.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = invoices.stream().map(InvoiceRef::id).collect(Collectors.toSet());
        Map<Long, List<LinkSettleRef>> linksByInv = linksByInvoice(ids);
        Map<Long, ReconInvoiceDiffEntity> storedByInv = storedByInvoice(ids);
        Map<Long, List<ReconDiffEventView>> eventsByInv = eventsByInvoice(ids);
        Map<String, List<ReconSnapshotView>> snapsByNo = snapshotsByInvoice(role);
        List<ReconInvoiceDiffView> out = new ArrayList<>();
        for (InvoiceRef inv : invoices) {
            Calc calc = ReconcileDiffCalcSupport.calc(inv,
                    linksByInv.getOrDefault(inv.id(), List.of()));
            ReconInvoiceDiffView view = ReconcileDiffMapping.view(inv, calc,
                    storedByInv.get(inv.id()), eventsByInv.getOrDefault(inv.id(), List.of()),
                    snapsByNo.getOrDefault(OaTexts.text(inv.invoiceNo()), List.of()));
            if (matches(view, checkFilter, progFilter)) {
                out.add(view);
            }
        }
        return out;
    }

    /** 单票差异行 (写端点回读用; 发票存在则必有行) */
    public ReconInvoiceDiffView rowOf(Long invoiceId, RoleView role) {
        return rows(String.valueOf(invoiceId), null, null, null, role).stream().findFirst()
                .orElseThrow(() -> ReconcileErrorCode.DIFF_NOT_FOUND.of());
    }

    private static boolean visibleTo(RoleView role) {
        return role != null && !role.supplierSession() && role.money();
    }

    /** 商务基线仅可见自己负责项目的差异; 其余金额基线 (财务/总监/管理员) 不限 */
    private Set<String> ownedProjects(RoleView role) {
        if (!ReconcileConstants.BASE_BUSINESS.equals(role.base())) {
            return null;
        }
        return Set.copyOf(refMapper.projectCodesByBizOwner(OaTexts.text(role.nickname())));
    }

    private List<InvoiceRef> filteredInvoices(String invFilter, String projFilter, Set<String> owned) {
        return refMapper.salesInvoices().stream()
                .filter(inv -> invFilter.isEmpty() || String.valueOf(inv.id()).equals(invFilter)
                        || invFilter.equals(OaTexts.text(inv.invoiceNo())))
                .filter(inv -> projFilter.isEmpty() || projFilter.equals(OaTexts.text(inv.projectCode())))
                .filter(inv -> owned == null || owned.contains(OaTexts.text(inv.projectCode())))
                .sorted(Comparator.comparing(InvoiceRef::id, Comparator.reverseOrder()))
                .collect(Collectors.toList());
    }

    private Map<Long, List<LinkSettleRef>> linksByInvoice(Set<Long> ids) {
        Map<Long, List<LinkSettleRef>> out = new LinkedHashMap<>();
        for (LinkSettleRef link : refMapper.allSalesLinks()) {
            if (ids.contains(link.invoiceId())) {
                out.computeIfAbsent(link.invoiceId(), k -> new ArrayList<>()).add(link);
            }
        }
        return out;
    }

    private Map<Long, ReconInvoiceDiffEntity> storedByInvoice(Set<Long> ids) {
        Map<Long, ReconInvoiceDiffEntity> out = new LinkedHashMap<>();
        for (ReconInvoiceDiffEntity row : diffMapper.selectList(Wrappers.<ReconInvoiceDiffEntity>lambdaQuery()
                .in(ReconInvoiceDiffEntity::getInvoiceId, ids))) {
            out.put(row.getInvoiceId(), row);
        }
        return out;
    }

    private Map<Long, List<ReconDiffEventView>> eventsByInvoice(Set<Long> ids) {
        Map<Long, List<ReconDiffEventView>> out = new LinkedHashMap<>();
        for (ReconInvoiceDiffEventEntity e : eventMapper.selectList(
                Wrappers.<ReconInvoiceDiffEventEntity>lambdaQuery()
                        .in(ReconInvoiceDiffEventEntity::getInvoiceId, ids)
                        .orderByAsc(ReconInvoiceDiffEventEntity::getId))) {
            out.computeIfAbsent(e.getInvoiceId(), k -> new ArrayList<>())
                    .add(ReconcileDiffMapping.event(e));
        }
        return out;
    }

    /** 历次确认快照 (按发票号分组, 新在前; 走时间线读服务已按角色脱敏) */
    private Map<String, List<ReconSnapshotView>> snapshotsByInvoice(RoleView role) {
        Map<String, List<ReconSnapshotView>> out = new LinkedHashMap<>();
        TimelineQuery query = TimelineQuery.of(null, null, "reconcile_diff", null, null, null,
                "CONFIRM_SNAPSHOT");
        for (TimelineRowView row : trailQuery.timeline(query, role)) {
            ReconSnapshotView snap = ReconcileDiffMapping.snapshot(row);
            if (snap != null) {
                out.computeIfAbsent(OaTexts.text(row.docCode()), k -> new ArrayList<>()).add(snap);
            }
        }
        return out;
    }

    private static boolean matches(ReconInvoiceDiffView view, String checkFilter, String progFilter) {
        return (checkFilter.isEmpty() || checkFilter.equals(view.checkStatus()))
                && (progFilter.isEmpty() || progFilter.equals(view.progressStatus()));
    }

    /** 读键常量引用 (供测试/文档对照) */
    public static String readKey() {
        return ReconcileConstants.KEY_DIFFS;
    }
}

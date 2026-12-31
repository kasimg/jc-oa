package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingAnalysisReadResult;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingBoardQuery;
import com.jc.oa.settle.dto.OperatingExportRequest;
import com.jc.oa.settle.dto.OperatingOverviewReadResult;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.dto.OperatingSummaryView;
import com.jc.oa.settle.service.support.SettleOperatingExportSheetSupport;
import com.jc.oa.settle.service.support.SettleReconcileExportXlsxSupport;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 经营看板导出服务 (POST /api/operating/export, ticket 09):
 * 与当前看板视图同筛选/同期间/同经营核算状态, 经 ReadGate 同键过闸取 hiddenColumns;
 * 隐藏列不入表头与行, 金额保持分精度; 受限角色导出不泄露客户侧金额/客户全称/收入预估/项目利润.
 */
@Service
@RequiredArgsConstructor
public class SettleOperatingExportService {

    private final ReadGate gate;
    private final PointGate pointGate;
    private final RoleViewSource roles;
    private final SettleOperatingQueryService queryService;
    private final SettleOperatingAnalysisQueryService analysisService;
    private final SettleOperatingBoardValidator validator;

    /** 导出产物: xlsx 字节 + 建议文件名 (下载头同源) */
    public record ExportFile(byte[] bytes, String fileName) {
    }

    @Transactional(readOnly = true)
    public ExportFile export(OperatingExportRequest req) {
        RoleView role = validator.exportRole(roles.current());
        OperatingExportRequest r = req == null ? emptyRequest() : req;
        boolean analysisMode = OaTexts.hasText(r.view())
                && !"overview".equals(OaTexts.trim(r.view()));
        if (!analysisMode) {
            return overviewExport(role, r);
        }
        return analysisExport(role, r);
    }

    private ExportFile overviewExport(RoleView role, OperatingExportRequest r) {
        OperatingBoardQuery query = boardQuery(r);
        List<OperatingProjectRowView> rows = queryService.overview(query);
        OperatingOverviewReadResult shell = validator.requireReadable(gate.pageByProjectTabs(
                SettleOperatingConstants.KEY_OVERVIEW, rows, role, pointGate,
                OperatingOverviewReadResult::new));
        OperatingSummaryView summary = queryService.summary(query);
        OperatingOverviewReadResult sumShell = gate.page(SettleOperatingConstants.KEY_OVERVIEW,
                summary, role, OperatingOverviewReadResult::new);
        Set<String> hidden = hiddenOf(shell, SettleOperatingConstants.KEY_OVERVIEW);
        List<OperatingProjectRowView> filtered = SettleOperatingExportFilterSupport
                .filterOverview(castOverview(shell.rows()), hidden, r);
        byte[] bytes = SettleReconcileExportXlsxSupport.build(SettleOperatingExportSheetSupport.build(
                sumShell.rows() == null ? null : summary, filtered, List.of(),
                hidden, hidden, false));
        return new ExportFile(bytes, fileName());
    }

    private ExportFile analysisExport(RoleView role, OperatingExportRequest r) {
        OperatingBoardQuery query = boardQuery(r);
        List<OperatingAnalysisRowView> rows = analysisService.analysis(r.view(), r.dimension(),
                r.sort(), query);
        OperatingAnalysisReadResult shell = validator.requireReadable(gate.page(
                SettleOperatingConstants.KEY_ANALYSIS, rows, role, OperatingAnalysisReadResult::new));
        OperatingSummaryView summary = queryService.summary(query);
        OperatingOverviewReadResult sumShell = gate.page(SettleOperatingConstants.KEY_OVERVIEW,
                summary, role, OperatingOverviewReadResult::new);
        Set<String> summaryHidden = hiddenOf(sumShell, SettleOperatingConstants.KEY_OVERVIEW);
        Set<String> detailHidden = Set.copyOf(shell.hiddenColumns()
                .getOrDefault(SettleOperatingConstants.KEY_ANALYSIS, List.of()));
        List<OperatingAnalysisRowView> filtered = SettleOperatingExportFilterSupport
                .filterAnalysis(castAnalysis(shell.rows()), detailHidden, r);
        byte[] bytes = SettleReconcileExportXlsxSupport.build(SettleOperatingExportSheetSupport.build(
                sumShell.rows() == null ? null : summary, List.of(), filtered,
                summaryHidden, detailHidden, true));
        return new ExportFile(bytes, fileName());
    }

    private static Set<String> hiddenOf(OperatingOverviewReadResult shell, String key) {
        return Set.copyOf(shell.hiddenColumns().getOrDefault(key, List.of()));
    }

    private static OperatingBoardQuery boardQuery(OperatingExportRequest r) {
        return new OperatingBoardQuery(r.periodType(), r.month(), r.from(), r.to(), r.project(),
                r.customer(), r.industry(), r.owner(), r.supplier(), r.payer(), r.asOf(),
                r.accountingState());
    }

    @SuppressWarnings("unchecked")
    private static List<OperatingProjectRowView> castOverview(Object narrowed) {
        return (List<OperatingProjectRowView>) narrowed;
    }

    @SuppressWarnings("unchecked")
    private static List<OperatingAnalysisRowView> castAnalysis(Object narrowed) {
        return (List<OperatingAnalysisRowView>) narrowed;
    }

    private static OperatingExportRequest emptyRequest() {
        return new OperatingExportRequest(null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    private static String fileName() {
        return String.format("经营总览_%s.xlsx", OaTime.today());
    }
}

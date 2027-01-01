package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryExportRequest;
import com.jc.oa.pricinghistory.dto.PricingHistoryQuery;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import com.jc.oa.pricinghistory.service.support.PricingHistoryExportSheetSupport;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 历史计价台账导出服务 (POST /api/pricingHistory/export, ticket 06):
 * 与页面同筛选、同读闸范围 (项目并集裁行 + 客户侧侧别收窄) 与同字段脱敏 (hiddenColumns 隐列),
 * 隐藏列不入表头/行; 受限角色导出件不泄露承接单价、客户结算价与客户全称.
 */
@Service
@RequiredArgsConstructor
public class PricingHistoryExportService {

    private static final String FILE_FMT = "历史计价台账_%s.xlsx";

    private final ReadGate gate;
    private final PointGate pointGate;
    private final RoleViewSource roles;
    private final PricingHistoryValidator validator;
    private final PricingHistoryQueryService queryService;

    private record ExportData(List<PricingHistoryView> rows, List<String> hidden) {
    }

    /** 导出产物: xlsx 字节 + 建议文件名 */
    public record ExportFile(byte[] bytes, String fileName) {
    }

    @Transactional(readOnly = true)
    public ExportFile export(PricingHistoryExportRequest req) {
        RoleView role = validator.exportRole(roles.current());
        PricingHistoryExportRequest r = req == null
                ? new PricingHistoryExportRequest(null, null, null, null, null, null, null, null, null,
                        null, null, null)
                : req;
        List<PricingHistoryView> rows = PricingHistoryConstants.DENY_BASES.contains(role.base())
                ? null : queryService.list(queryOf(r), role);
        ExportData data = validator.requireReadable(gate.pageByProjectTabs(
                PricingHistoryConstants.READ_KEY, rows, role, pointGate,
                (narrowed, hidden) -> narrowed == null ? null : new ExportData(cast(narrowed),
                        hidden.getOrDefault(PricingHistoryConstants.READ_KEY, List.of())),
                "act:pricingHistory.all"));
        List<PricingHistoryView> filtered = PricingHistoryExportFilterSupport.filterAndSort(
                data.rows(), Set.copyOf(data.hidden()), r);
        byte[] bytes = PricingHistoryExportSheetSupport.build(filtered, data.hidden());
        return new ExportFile(bytes, String.format(FILE_FMT, OaTime.today()));
    }

    private static PricingHistoryQuery queryOf(PricingHistoryExportRequest r) {
        return new PricingHistoryQuery(r.project(), r.customer(), r.supplier(), r.from(), r.to(),
                r.dataType(), r.unit(), r.condition(), r.side(), r.entryKind(), null, null,
                r.base(), r.executionDetailId());
    }

    @SuppressWarnings("unchecked")
    private static List<PricingHistoryView> cast(Object narrowed) {
        return (List<PricingHistoryView>) narrowed;
    }
}

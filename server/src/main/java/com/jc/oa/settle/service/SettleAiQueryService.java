package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.dto.SettleAiApplyRowView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 结算申请筛选查询窗口 (消费域 ai): 复用结算申请读源, 按项目编号/周期/供应商/状态/批次/仅我负责筛选,
 * 并回传本人是否可执行商务退回的只读提示。行集仍由 AI 侧过 ReadGate settleApplies 收窄链。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleAiQueryService {

    private final SettleQueryService queryService;
    private final SettleLookupService lookup;
    private final ProjectNoQuery projectNoQuery;
    private final SettleBizApproveGate bizGate;
    private final SettleBizReturnGuard returnGuard;
    private final RoleViewSource roleViews;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillMapper billMapper;

    /** 筛选查询 (按 code 降序): 只读提示与商务退回同源判定 */
    public List<SettleAiApplyRowView> search(String project, String period, String supplier,
            String statusList, String batch, boolean onlyMyBiz) {
        Set<Integer> statuses = statusesOf(statusList);
        if (hasText(statusList) && statuses.isEmpty()) {
            return List.of();
        }
        Map<Long, String> projCodes = lookup.projectCodes();
        Map<Long, String> supNames = lookup.supplierNames();
        Map<String, String> projNames = lookup.projectNamesByCode();
        List<SettleApplyEntity> all = queryService.visibleApplyRows();
        Map<Long, Set<String>> owners = bizGate.bizOwnersOf(projectIds(all));
        RoleView role = roleViews.current();
        String me = trim(role.nickname());
        List<SettleApplyEntity> matched = all.stream()
                .filter(r -> matches(r, project, period, supplier, statuses, batch, projCodes, supNames))
                .filter(r -> !onlyMyBiz || owners.getOrDefault(r.getProjectId(), Set.of()).contains(me))
                .toList();
        Set<Long> active = activeIdsOf(matched);
        List<SettleAiApplyRowView> out = new ArrayList<>();
        for (SettleApplyEntity row : matched) {
            out.add(rowOf(row, role, me, owners, active, projCodes, projNames, supNames));
        }
        return out;
    }

    private SettleAiApplyRowView rowOf(SettleApplyEntity row, RoleView role, String me,
            Map<Long, Set<String>> owners, Set<Long> active, Map<Long, String> projCodes,
            Map<String, String> projNames, Map<Long, String> supNames) {
        String projCode = projCodes.getOrDefault(row.getProjectId(), "");
        boolean owner = bizGate.canBizReturn(row.getProjectId(), role)
                || owners.getOrDefault(row.getProjectId(), Set.of()).contains(me);
        SettleBizReturnGuard.Block block = returnGuard.hint(owner,
                row.getStatus() == null ? -1 : row.getStatus(), active.contains(row.getId()));
        Hint hint = new Hint(block == null, block == null ? null : block.code(),
                block == null ? null : block.message());
        String pname = hasText(row.getProjectName()) ? row.getProjectName()
                : projNames.getOrDefault(projCode, "");
        String sname = hasText(row.getSupplierName()) ? row.getSupplierName()
                : supNames.getOrDefault(row.getSupplierId(), "");
        return new SettleAiApplyRowView(row.getCode(), text(row.getBatchCode()), projCode, pname,
                projectNoQuery.supNo(row.getSupplierId()), sname, text(row.getPeriod()),
                text(row.getPayMonth()), SettleMapping.moneyOut(row.getAmountTotal()),
                row.getStatus() == null ? -1 : row.getStatus(),
                SettleMapping.stateText(row.getStatus()), row.getVersion(), hint.returnable(),
                hint.code(), hint.message());
    }

    private Set<Long> activeIdsOf(List<SettleApplyEntity> rows) {
        return SettleBillBindingSupport.activeApplyIds(
                rows.stream().map(SettleApplyEntity::getId).toList(), billApplyMapper, billMapper);
    }

    private static List<Long> projectIds(List<SettleApplyEntity> rows) {
        return rows.stream().map(SettleApplyEntity::getProjectId).filter(id -> id != null)
                .distinct().toList();
    }

    private static Set<Integer> statusesOf(String raw) {
        Set<Integer> out = new LinkedHashSet<>();
        if (!hasText(raw)) {
            return out;
        }
        for (String token : raw.split(",")) {
            String value = trim(token);
            if (value.isEmpty()) {
                continue;
            }
            Integer code = codeOf(value);
            if (code != null) {
                out.add(code);
            }
        }
        return out;
    }

    private static Integer codeOf(String value) {
        for (int i = 0; i < SettleMapping.STATE_TEXT.length; i++) {
            if (SettleMapping.STATE_TEXT[i].equals(value)) {
                return i;
            }
        }
        return value.matches("\\d{1,9}") ? Integer.valueOf(value) : null;
    }

    private boolean matches(SettleApplyEntity row, String project, String period,
            String supplier, Set<Integer> statuses, String batch, Map<Long, String> projCodes,
            Map<Long, String> supNames) {
        if (hasText(project) && !trim(project).equals(projCodes.get(row.getProjectId()))) {
            return false;
        }
        if (hasText(period) && !trim(period).equals(text(row.getPeriod()))) {
            return false;
        }
        if (!statuses.isEmpty() && !statuses.contains(row.getStatus())) {
            return false;
        }
        if (hasText(batch) && !trim(batch).equals(text(row.getBatchCode()))) {
            return false;
        }
        return supplierMatches(row, supplier, supNames);
    }

    private boolean supplierMatches(SettleApplyEntity row, String supplier,
            Map<Long, String> supNames) {
        if (!hasText(supplier)) {
            return true;
        }
        String needle = trim(supplier);
        String code = projectNoQuery.supNo(row.getSupplierId());
        if (needle.equalsIgnoreCase(code)
                || needle.equals(String.valueOf(row.getSupplierId()))) {
            return true;
        }
        String name = hasText(row.getSupplierName()) ? row.getSupplierName()
                : supNames.getOrDefault(row.getSupplierId(), "");
        return name.contains(needle);
    }

    private record Hint(boolean returnable, String code, String message) {
    }
}

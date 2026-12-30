package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleBizSummaryView;
import com.jc.oa.settle.dto.SettleCustomerApplyView;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.dto.SettleCustomerPeriodView;
import com.jc.oa.settle.dto.SettleCustomerView;
import com.jc.oa.settle.dto.SettleProjectSummaryView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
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
 * 客户结算读服务 (GET /api/settleCustomer + 聚合读口入口):
 * 读口服务先判 requireBizViewer (供应商会话不抛异常, 交 ReadGate denyBases 整键不发);
 * 主行 = 项目客户计价行 (存量回退旧组合行 5 元组), 下挂执行计价明细;
 * 供应商应付 = 同项目同月所有已结算申请金额之和 (多批全计), 待结算金额单列, 草稿/已回退不计。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleCustomerQueryService {

    private final SettleProjectRefMapper projectMapper;
    private final SettleCustomerPeriodQueryService periodQuery;
    private final SettleCustomerCycleQuery cycleQuery;
    private final SettleCustomerValidator validator;
    private final SettleBizApproveGate bizGate;
    private final SettleCustomerSummaryQueryService summaryQuery;
    private final SettleQueryService queryService;
    private final RoleViewSource roleViews;
    private final SettleCustomerTemplateQuery templateQuery;
    private final SettleCustomerSupplierQuery supplierLoader;
    private final SettleCustomerViewAssembler viewAssembler;

    /** GET /api/settleCustomer: 供应商会话留给 ReadGate 整键不发; 其余先过业务闸再判月份 */
    public SettleCustomerView customerView(String projectCode, String month) {
        if (supplierSession()) {
            return placeholderCustomer(projectCode, month);
        }
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(projectCode);
        bizGate.requireBizViewer(project.pid());
        return loadView(project, validator.requireMonth(month));
    }

    /** 读/存共用视图装载 (不做业务闸/参数校验, 调用方已判): 同归属月可多期, 合计为各期之和 */
    public SettleCustomerView loadView(SettleProjectRefMapper.CustomerProjRef project, String month) {
        List<SettleCustomerTemplateQuery.Row> templates = templateQuery.rows(project);
        List<SettleCustomerTemplateQuery.Row> allRows = templateQuery.allRows(project);
        List<SettleCustomerEntity> headers = periodQuery.headers(project.pid(), month);
        boolean exists = !headers.isEmpty();
        List<SettleCustomerLineEntity> stored = exists ? periodQuery.linesOf(headers) : List.of();
        BigDecimal total = periodQuery.total(headers);
        List<SettleCustomerPeriodView> periods = periodQuery.periodViews(headers);
        boolean needsVerify = periodQuery.needsVerify(headers);
        SettleCustomerCycleView cycle = cycleQuery.viewOf(project);
        Map<Long, SettleProjectRefMapper.CustStageRef> dict =
                SettleCustomerMapping.stageDict(projectMapper.customerStages());
        Map<String, String> stageToCs = SettleCustomerMapping.stageToCs(
                SettleCustomerMapping.customerStageIds(project.pcss(), project.pcs()), dict);
        List<SettleProjectRefMapper.ExecDetailRef> details = projectMapper.execDetails(project.pid());
        List<SettleApplyEntity> monthApplies = monthApplies(project.pid(), month);
        SettleCustomerSupplierQuery.Loaded loaded = supplierLoader.load(project, month,
                monthApplies, templates, details, stageToCs);
        SettleCustomerApplyView apply = applyView(monthApplies);
        return viewAssembler.build(project, month, templates, allRows, stored, exists, total,
                loaded, details, stageToCs, apply, cycle, periods, needsVerify);
    }

    /** GET /api/settleProjectSummary: PM 视角同构树 (无客户字段) */
    public SettleProjectSummaryView projectSummary(String projectCode, String month) {
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(projectCode);
        return summaryQuery.projectSummary(project, validator.requireMonth(month));
    }

    /** GET /api/settleBizSummary: 商务视角 (服务先判 requireBizViewer; 供应商会话留 ReadGate) */
    public SettleBizSummaryView bizSummary(String projectCode, String month) {
        if (supplierSession()) {
            return placeholderBiz(projectCode, month);
        }
        SettleProjectRefMapper.CustomerProjRef project = validator.requireProject(projectCode);
        bizGate.requireBizViewer(project.pid());
        return summaryQuery.bizSummary(project, validator.requireMonth(month));
    }

    private boolean supplierSession() {
        RoleView role = roleViews.current();
        return role != null && role.supplierSession();
    }

    private List<SettleApplyEntity> monthApplies(Long projectId, String month) {
        return queryService.applyRows().stream()
                .filter(row -> projectId.equals(row.getProjectId())
                        && month.equals(OaTexts.text(row.getPeriod())))
                .toList();
    }

    /** 当前申请批 (同月非草稿取单号最新一批; 兼容核对当前批金额/状态) */
    private SettleCustomerApplyView applyView(List<SettleApplyEntity> monthApplies) {
        List<SettleApplyEntity> batch = nonDraft(monthApplies);
        if (batch.isEmpty()) {
            return null;
        }
        List<SettleApplyEntity> picked = latestBatch(batch);
        List<SettleApplyView> views = queryService.viewsOf(picked);
        return new SettleCustomerApplyView(batchKey(picked.get(0)), batchStateOf(picked),
                supplierCount(views), views);
    }

    /** 同项目同结算月非草稿申请取单号最新一批 (兼容旧读法; 批内单号升序) */
    static List<SettleApplyEntity> latestMonthBatch(List<SettleApplyEntity> rows, Long projectId, String month) {
        List<SettleApplyEntity> nonDraft = new ArrayList<>();
        for (SettleApplyEntity row : rows) {
            if (isApplyOf(row, projectId, month)) {
                nonDraft.add(row);
            }
        }
        return nonDraft.isEmpty() ? List.of() : latestBatch(nonDraft);
    }

    private static List<SettleApplyEntity> nonDraft(List<SettleApplyEntity> rows) {
        List<SettleApplyEntity> out = new ArrayList<>();
        for (SettleApplyEntity row : rows) {
            if (!Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(row.getStatus())) {
                out.add(row);
            }
        }
        return out;
    }

    /** 批内一致状态词 (不一致/空批 → "") */
    static String batchStateOf(List<SettleApplyEntity> batch) {
        if (batch.isEmpty()) {
            return EMPTY;
        }
        String first = SettleMapping.stateText(batch.get(0).getStatus());
        return batch.stream().allMatch(row -> first.equals(SettleMapping.stateText(row.getStatus())))
                ? first : EMPTY;
    }

    private static boolean isApplyOf(SettleApplyEntity row, Long projectId, String month) {
        return projectId.equals(row.getProjectId()) && month.equals(OaTexts.text(row.getPeriod()))
                && !Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(row.getStatus());
    }

    /** 多条非草稿批: 取批内最大单号所在的批 (不报错), 批内按单号升序 */
    private static List<SettleApplyEntity> latestBatch(List<SettleApplyEntity> rows) {
        Map<String, List<SettleApplyEntity>> byBatch = new LinkedHashMap<>();
        for (SettleApplyEntity row : rows) {
            byBatch.computeIfAbsent(batchKey(row), k -> new ArrayList<>()).add(row);
        }
        String bestKey = null;
        String bestMax = null;
        for (Map.Entry<String, List<SettleApplyEntity>> entry : byBatch.entrySet()) {
            String max = maxCode(entry.getValue());
            if (bestMax == null || max.compareTo(bestMax) > 0) {
                bestMax = max;
                bestKey = entry.getKey();
            }
        }
        List<SettleApplyEntity> picked = new ArrayList<>(byBatch.get(bestKey));
        picked.sort(Comparator.comparing((SettleApplyEntity row) -> OaTexts.text(row.getCode())));
        return picked;
    }

    private static String maxCode(List<SettleApplyEntity> rows) {
        String max = EMPTY;
        for (SettleApplyEntity row : rows) {
            String code = OaTexts.text(row.getCode());
            if (code.compareTo(max) > 0) {
                max = code;
            }
        }
        return max;
    }

    /** 批键: batch_code 空 = 单张, 回落自身单号 (与 SettleApplyView.batch 同式) */
    private static String batchKey(SettleApplyEntity row) {
        return OaTexts.hasText(row.getBatchCode()) ? row.getBatchCode() : OaTexts.text(row.getCode());
    }

    private static Integer supplierCount(List<SettleApplyView> rows) {
        Set<String> sups = new LinkedHashSet<>();
        for (SettleApplyView row : rows) {
            sups.add(row.sup());
        }
        return sups.size();
    }

    private static SettleCustomerView placeholderCustomer(String project, String month) {
        return new SettleCustomerView(OaTexts.text(project), EMPTY, OaTexts.text(month), false, false,
                SettleMapping.moneyOut(BigDecimal.ZERO), List.of(), null,
                SettleMapping.moneyOut(BigDecimal.ZERO), List.of(),
                SettleMapping.moneyOut(BigDecimal.ZERO), SettleCustomerCycleQuery.defaultView(project, ""),
                List.of(), false, List.of());
    }

    private static SettleBizSummaryView placeholderBiz(String project, String month) {
        return new SettleBizSummaryView(OaTexts.text(project), EMPTY, OaTexts.text(month),
                SettleMapping.moneyOut(BigDecimal.ZERO), List.of(), false, null, null,
                SettleMapping.moneyOut(BigDecimal.ZERO), SettleMapping.moneyOut(BigDecimal.ZERO),
                SettleMapping.moneyOut(BigDecimal.ZERO), SettleMapping.moneyOut(BigDecimal.ZERO),
                null, null, null);
    }
}

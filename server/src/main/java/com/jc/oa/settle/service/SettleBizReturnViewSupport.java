package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleBizReturnConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBizReturnBatchView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.service.SettleBizReturnGuard.Evaluation;
import com.jc.oa.settle.service.SettleBizReturnSupport.Group;
import com.jc.oa.settle.service.SettleBizReturnSupport.Missing;
import com.jc.oa.settle.service.SettleBizReturnSupport.Resolution;
import com.jc.oa.settle.service.SettleBizReturnValidator.Input;
import com.jc.oa.settle.service.SettleBizReturnWriteService.Outcome;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 商务退回预检/执行回执装配 (汇总计数 + 逐批/逐项明细), 与写体解耦只读实体。 */
@Component
@RequiredArgsConstructor
public class SettleBizReturnViewSupport {

    private final SettleBizReturnGuard guard;
    private final SettleProjectRefMapper projectMapper;
    private final ProjectNoQuery projectNoQuery;
    private final SettleLookupService lookup;

    public SettleBizReturnPreviewView preview(Resolution resolution, Input input) {
        Map<Long, String> projCodes = projCodes();
        Map<Long, String> supNames = lookup.supplierNames();
        List<SettleBizReturnPreviewView.Unit> units = new ArrayList<>();
        for (Group group : resolution.groups()) {
            units.add(previewUnit(group, input, projCodes, supNames));
        }
        for (Missing missing : resolution.missing()) {
            units.add(missingUnit(missing));
        }
        return summarise(units);
    }

    public SettleBizReturnBatchView batch(List<Outcome> outcomes, List<Missing> missing,
            Input input) {
        Map<Long, String> supNames = lookup.supplierNames();
        List<SettleBizReturnBatchView.Unit> units = new ArrayList<>();
        BigDecimal successAmount = BigDecimal.ZERO;
        for (Outcome outcome : outcomes) {
            units.add(batchUnit(outcome, input, supNames));
            if (outcome.success()) {
                for (SettleApplyEntity row : outcome.rows()) {
                    successAmount = successAmount.add(OaTexts.nvl(row.getAmountTotal()));
                }
            }
        }
        for (Missing item : missing) {
            units.add(missingBatchUnit(item));
        }
        return summariseBatch(units, successAmount);
    }

    private SettleBizReturnPreviewView.Unit previewUnit(Group group, Input input,
            Map<Long, String> projCodes, Map<Long, String> supNames) {
        Evaluation eval = guard.evaluate(group.rows(), group.batchCode(), input);
        List<SettleBizReturnPreviewView.Item> items = new ArrayList<>();
        for (SettleApplyEntity row : group.rows()) {
            boolean expanded = isExpanded(row, group.batchCode(), input);
            items.add(previewItem(row, group.batchCode(), input, eval, expanded, projCodes, supNames));
        }
        SettleBizReturnGuard.Block block = eval.block();
        String repReason = eval.reasons().get(group.rows().get(0).getId());
        return new SettleBizReturnPreviewView.Unit(group.batchKey(), group.batchCode(),
                items.stream().anyMatch(SettleBizReturnPreviewView.Item::expanded),
                eval.status(), SettleMapping.stateText(eval.status()), eval.version(),
                OaTexts.text(repReason), eval.needCommunication(), input.communicated(),
                eval.reversible(), blockCode(block), blockMessage(block), items);
    }

    private SettleBizReturnPreviewView.Item previewItem(SettleApplyEntity row, String batchCode,
            Input input, Evaluation eval, boolean expanded, Map<Long, String> projCodes,
            Map<Long, String> supNames) {
        SettleBizReturnGuard.Block block = eval.block();
        String reason = eval.reasons().get(row.getId());
        boolean snapshotMatch = !SettleBizReturnConstants.BLOCK_SNAPSHOT_MISMATCH
                .equals(blockCode(block));
        return new SettleBizReturnPreviewView.Item(row.getCode(), text(row.getBatchCode()),
                projCodes.getOrDefault(row.getProjectId(), ""), text(row.getProjectName()),
                projectNoQuery.supNo(row.getSupplierId()), supplierName(row, supNames),
                text(row.getPeriod()), text(row.getPayMonth()),
                SettleMapping.moneyOut(row.getAmountTotal()),
                eval.status(), SettleMapping.stateText(eval.status()), eval.version(),
                expanded, OaTexts.text(reason), eval.needCommunication(), eval.reversible(),
                snapshotMatch, blockCode(block), blockMessage(block));
    }

    private static SettleBizReturnPreviewView.Unit missingUnit(Missing missing) {
        SettleBizReturnPreviewView.Item item = new SettleBizReturnPreviewView.Item(
                missing.id(), "", "", "", "", "", "", "", "0.00", -1, "", null, false, "",
                false, false, false, SettleBizReturnConstants.BLOCK_NOT_FOUND,
                SettleBizReturnConstants.MSG_NOT_FOUND);
        return new SettleBizReturnPreviewView.Unit(missing.id(), null, false, -1, "", null, "",
                false, false, false, SettleBizReturnConstants.BLOCK_NOT_FOUND,
                SettleBizReturnConstants.MSG_NOT_FOUND, List.of(item));
    }

    private SettleBizReturnBatchView.Unit batchUnit(Outcome outcome, Input input,
            Map<Long, String> supNames) {
        Group group = outcome.group();
        List<SettleBizReturnBatchView.Item> items = new ArrayList<>();
        boolean expanded = false;
        for (SettleApplyEntity row : outcome.rows()) {
            boolean rowExpanded = isExpanded(row, group.batchCode(), input);
            expanded = expanded || rowExpanded;
            items.add(new SettleBizReturnBatchView.Item(row.getCode(),
                    projectNoQuery.supNo(row.getSupplierId()), supplierName(row, supNames),
                    SettleMapping.moneyOut(row.getAmountTotal()), rowExpanded, outcome.success(),
                    outcome.newVersion(), outcome.blockCode(), outcome.blockMessage()));
        }
        int oldStatus = outcome.rows().isEmpty() ? -1 : outcome.rows().get(0).getStatus();
        int status = outcome.success() ? SettleConstants.APPLY_STATUS_RETURNED : oldStatus;
        return new SettleBizReturnBatchView.Unit(group.batchKey(), group.batchCode(), expanded,
                status, SettleMapping.stateText(status), outcome.success(), outcome.blockCode(),
                outcome.blockMessage(), outcome.newVersion(), items);
    }

    private static SettleBizReturnBatchView.Unit missingBatchUnit(Missing missing) {
        SettleBizReturnBatchView.Item item = new SettleBizReturnBatchView.Item(missing.id(), "", "",
                "0.00", false, false, null, SettleBizReturnConstants.BLOCK_NOT_FOUND,
                SettleBizReturnConstants.MSG_NOT_FOUND);
        return new SettleBizReturnBatchView.Unit(missing.id(), null, false, -1, "", false,
                SettleBizReturnConstants.BLOCK_NOT_FOUND, SettleBizReturnConstants.MSG_NOT_FOUND,
                null, List.of(item));
    }

    private static SettleBizReturnPreviewView summarise(List<SettleBizReturnPreviewView.Unit> units) {
        int total = 0;
        int reversible = 0;
        int needConfirm = 0;
        int blocked = 0;
        boolean expansion = false;
        Set<String> suppliers = new LinkedHashSet<>();
        BigDecimal amount = BigDecimal.ZERO;
        for (SettleBizReturnPreviewView.Unit unit : units) {
            expansion = expansion || unit.expanded();
            for (SettleBizReturnPreviewView.Item item : unit.items()) {
                total++;
                expansion = expansion || item.expanded();
                if (hasText(item.supplierCode())) {
                    suppliers.add(item.supplierCode());
                }
                if (item.reversible()) {
                    reversible++;
                    amount = amount.add(OaTexts.nvl(SettleMapping.num(item.amount())));
                } else if (SettleBizReturnConstants.BLOCK_NEED_COMMUNICATION.equals(item.blockCode())) {
                    needConfirm++;
                } else {
                    blocked++;
                }
            }
        }
        return new SettleBizReturnPreviewView(total, units.size(), reversible, needConfirm, blocked,
                suppliers.size(), SettleMapping.moneyOut(amount), expansion, units);
    }

    private static SettleBizReturnBatchView summariseBatch(
            List<SettleBizReturnBatchView.Unit> units, BigDecimal successAmount) {
        int total = 0;
        int success = 0;
        int skipped = 0;
        for (SettleBizReturnBatchView.Unit unit : units) {
            total += unit.items().size();
            if (unit.success()) {
                success += unit.items().size();
            } else {
                skipped += unit.items().size();
            }
        }
        String result = success == 0 ? SettleBizReturnConstants.RESULT_ALL_SKIPPED
                : skipped == 0 ? SettleBizReturnConstants.RESULT_ALL_SUCCESS
                : SettleBizReturnConstants.RESULT_PARTIAL_SUCCESS;
        return new SettleBizReturnBatchView(result, total, success, skipped,
                SettleMapping.moneyOut(successAmount), units);
    }

    private Map<Long, String> projCodes() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (SettleProjectRefMapper.PrjCodeRef row : projectMapper.codeIndex()) {
            if (row.pid() != null && row.pcode() != null) {
                out.putIfAbsent(row.pid(), row.pcode());
            }
        }
        return out;
    }

    private static String supplierName(SettleApplyEntity row, Map<Long, String> supNames) {
        return hasText(row.getSupplierName()) ? row.getSupplierName()
                : supNames.getOrDefault(row.getSupplierId(), "");
    }

    private static boolean isExpanded(SettleApplyEntity row, String batchCode, Input input) {
        boolean direct = input.itemOf(text(row.getCode())) != null
                || (hasText(batchCode) && input.itemOf(batchCode) != null);
        return hasText(batchCode) && !direct;
    }

    private static String blockCode(SettleBizReturnGuard.Block block) {
        return block == null ? null : block.code();
    }

    private static String blockMessage(SettleBizReturnGuard.Block block) {
        return block == null ? null : block.message();
    }
}

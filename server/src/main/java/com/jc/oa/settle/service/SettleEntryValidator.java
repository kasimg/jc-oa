package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleLineRequest;
import com.jc.oa.settle.dto.SettleResubmitItemRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineGate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 入链闸 (提交态发起/草稿提交/修改重提三处入口同过): 门户账号、金额合计大于 0、
 * 月份格式 YYYY-MM、库内明细「至少一行数量大于 0 + 组合仍在计价内 + 快照类型/单位一致」。
 * 草稿保存不拦门户账号与金额; 带修改的重提明细闸维持 {@link SettleResubmitValidator} 现状。
 */
@Component
@RequiredArgsConstructor
public class SettleEntryValidator {

    private static final String ARROW = " → ";

    private final SettleRefMapper refMapper;
    private final SettleProjectRefMapper projectRefMapper;
    private final SettleApplyLineMapper lineMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillMapper billMapper;
    private final SettleLineStore lineStore;
    private final SettlePricingGate pricingGate;
    private final SettleViewAssembler assembler;

    /** 门户账号闸: 供应商须有启用、未删、s00xx 约定门户账号 (文案点名供应商) */
    public void checkPortalAccount(Long supId, String supName) {
        if (supId == null || !refMapper.supplierIdsWithAccount().contains(supId)) {
            throw SettleErrorCode.ENTRY_SUP_NO_ACCOUNT.of(supName);
        }
    }

    /** 金额合计闸: 服务端口径合计必须大于 0 (纯扣罚付不出结算单) */
    public void checkAmountTotal(BigDecimal total) {
        if (total == null || total.signum() <= 0) {
            throw SettleErrorCode.ENTRY_AMOUNT_NOT_POSITIVE.of();
        }
    }

    /** 月份格式闸: 结算周期与付款月份须为 YYYY-MM (与客户结算月份同一判据) */
    public void checkMonthFormat(String period, String payMonth) {
        if (!SettleMapping.monthOk(period) || !SettleMapping.monthOk(payMonth)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 提交级明细闸 (草稿提交/不带修改的重提): 按库内明细重过数量>0、组合归属与类型/单位快照一致性 */
    public void checkStoredLines(SettleApplyEntity row) {
        List<SettleApplyLineEntity> lines = lineMapper.selectList(
                Wrappers.<SettleApplyLineEntity>lambdaQuery()
                        .eq(SettleApplyLineEntity::getApplyId, row.getId())
                        .orderByAsc(SettleApplyLineEntity::getId));
        Map<Long, String> stages = assembler.loadStages();
        List<SettleLineRequest> requests = toRequests(lines, stages);
        if (!SettleLineGate.linesOk(requests)) {
            throw SettleErrorCode.LINE_QTY_ALL_ZERO.of();
        }
        checkLineSnapshots(lines, stages);
        pricingGate.requireLineCombos(row.getProjectId(), row.getSupplierId(), requests);
    }

    /** 快照一致性闸 (ADR 0011/0013): 草稿直提或原样重提时比对明细快照与执行计价明细最新可用性及类型/单位/
     *  环节/队列/备注 */
    private void checkLineSnapshots(List<SettleApplyLineEntity> lines, Map<Long, String> stages) {
        List<Long> comboIds = lines.stream()
                .map(SettleApplyLineEntity::getCombinationRowId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (comboIds.isEmpty()) {
            return;
        }
        Map<Long, SettleProjectRefMapper.ComboMetaRef> metas = new LinkedHashMap<>();
        for (SettleProjectRefMapper.ComboMetaRef meta : projectRefMapper.comboMetas(comboIds)) {
            metas.put(meta.cid(), meta);
        }
        for (int i = 0; i < lines.size(); i++) {
            assertLineSnapshotMatches(lines.get(i), i, metas, stages);
        }
    }

    private static void assertLineSnapshotMatches(SettleApplyLineEntity line, int idx,
            Map<Long, SettleProjectRefMapper.ComboMetaRef> metas, Map<Long, String> stages) {
        Long cid = line.getCombinationRowId();
        if (cid == null || cid <= 0) {
            return;
        }
        String snapType = OaTexts.trim(line.getDataType());
        String snapUnit = OaTexts.trim(line.getUnit());
        String label = snapType + " · " + snapUnit;
        SettleProjectRefMapper.ComboMetaRef meta = metas.get(cid);
        if (meta == null) {
            throw stale(idx, label, label + " 已不存在");
        }
        if (!meta.available()) {
            throw SettleErrorCode.LINE_COMBO_UNAVAILABLE.of(idx + 1, label);
        }
        String diff = snapshotDiffs(line, snapType, snapUnit, meta, stages);
        if (!diff.isEmpty()) {
            throw stale(idx, label, diff);
        }
    }

    private static String snapshotDiffs(SettleApplyLineEntity line, String snapType, String snapUnit,
            SettleProjectRefMapper.ComboMetaRef meta, Map<Long, String> stages) {
        List<String> out = new ArrayList<>();
        String curType = OaTexts.trim(meta.dataType());
        String curUnit = OaTexts.trim(meta.unit());
        if (!snapType.equals(curType) || !snapUnit.equals(curUnit)) {
            out.add(snapType + " · " + snapUnit + ARROW + curType + " · " + curUnit);
        }
        String snapStage = OaTexts.trim(stages.getOrDefault(line.getId(), EMPTY));
        if (!snapStage.equals(OaTexts.trim(meta.stage()))) {
            out.add("执行环节：" + snapStage + ARROW + OaTexts.trim(meta.stage()));
        }
        String snapQueue = OaTexts.trim(line.getQueue());
        if (!snapQueue.equals(OaTexts.trim(meta.queue()))) {
            out.add("队列：" + snapQueue + ARROW + OaTexts.trim(meta.queue()));
        }
        String snapRemark = OaTexts.trim(line.getPricingRemark());
        if (!snapRemark.equals(OaTexts.trim(meta.remark()))) {
            out.add("计价备注：" + snapRemark + ARROW + OaTexts.trim(meta.remark()));
        }
        return String.join("、", out);
    }

    private static BizException stale(int idx, String label, String diff) {
        return SettleErrorCode.ENTRY_LINE_SNAPSHOT_STALE.of(
                "第 " + (idx + 1) + " 行「" + label + "」：" + diff);
    }

    private static List<SettleLineRequest> toRequests(List<SettleApplyLineEntity> lines,
            Map<Long, String> stages) {
        return lines.stream().map(l -> new SettleLineRequest(
                l.getCombinationRowId() == null ? null : String.valueOf(l.getCombinationRowId()),
                l.getDataType(), l.getUnit(), stages.getOrDefault(l.getId(), EMPTY),
                l.getQty(), l.getPrice(), l.getAmount(), l.getCoef(), l.getListPrice(),
                l.getPriceEdited(), l.getAmountEdited(), l.getBonus(), l.getRemark())).toList();
    }

    /** 库内合计兜底 (null 当 0 必拒) */
    public static BigDecimal totalOf(SettleApplyEntity row) {
        return nvl(row.getAmountTotal());
    }

    /** 草稿提交整批入口闸: 逐行过月份/门户账号/合计/库内明细 */
    public void checkDraftSubmit(List<SettleApplyEntity> rows) {
        for (SettleApplyEntity row : rows) {
            checkMonthFormat(row.getPeriod(), row.getPayMonth());
            checkPortalAccount(row.getSupplierId(), row.getSupplierName());
            checkAmountTotal(totalOf(row));
            checkStoredLines(row);
        }
    }

    /** 修改重提整批入口闸: 带修改行取本轮重算值, 不带修改行取库内值与库内明细 */
    public void checkResubmit(List<SettleApplyEntity> rows, List<SettleResubmitItemRequest> edits) {
        for (SettleApplyEntity row : rows) {
            SettleResubmitItemRequest edit = edits.stream()
                    .filter(e -> row.getCode().equals(e.id())).findFirst().orElse(null);
            checkMonthFormat(edit != null ? edit.month() : row.getPeriod(),
                    edit != null ? edit.payMonth() : row.getPayMonth());
            checkPortalAccount(row.getSupplierId(), row.getSupplierName());
            checkAmountTotal(edit != null ? lineStore.totals(edit.lines())[0] : totalOf(row));
            if (edit == null) {
                checkStoredLines(row);
            }
        }
    }

    /** 已结算后驳回前置闸: 批内任一行挂在在用结算单 (状态不是已退回) 上即拒 */
    public void checkSettledUnbound(List<SettleApplyEntity> rows) {
        List<Long> ids = rows.stream().map(SettleApplyEntity::getId).toList();
        List<SettleBillApplyEntity> links = billApplyMapper.selectList(
                Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .in(SettleBillApplyEntity::getApplyId, ids));
        if (links.isEmpty()) {
            return;
        }
        List<Long> billIds = links.stream().map(SettleBillApplyEntity::getBillId).distinct().toList();
        boolean bound = !billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .in(SettleBillEntity::getId, billIds)
                .ne(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_RETURNED)).isEmpty();
        if (bound) {
            throw SettleErrorCode.SETTLED_APPLY_BOUND.of();
        }
    }
}

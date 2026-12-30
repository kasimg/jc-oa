package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleResubmitItemRequest;
import com.jc.oa.settle.dto.SettleResubmitRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleLineGate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 修改重提本轮修改的校验 (V236 /resubmit): 表头必填/付款月不早于结算周期/明细行级闸/组合归属闸,
 * 判据与 /create 提交态同口径; 旧客户端不带修改字段时返回空表 (只走状态)。
 */
@Component
@RequiredArgsConstructor
public class SettleResubmitValidator {

    private final SettlePricingGate pricingGate;

    /** 归一并通过全部校验的逐行修改 (flat 字段落到锚行; items 按单号对位) */
    public List<SettleResubmitItemRequest> edits(List<SettleApplyEntity> rows, SettleApplyEntity anchor,
            SettleResubmitRequest req) {
        List<SettleResubmitItemRequest> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        addFlat(req, anchor, out, seen);
        addItems(req.items(), rows, out, seen);
        for (SettleResubmitItemRequest edit : out) {
            check(edit, rowOf(rows, edit.id()));
        }
        return out;
    }

    private static void addFlat(SettleResubmitRequest req, SettleApplyEntity anchor,
            List<SettleResubmitItemRequest> out, Set<String> seen) {
        if (!hasFlatEdit(req)) {
            return;
        }
        out.add(new SettleResubmitItemRequest(anchor.getCode(), req.month(), req.payMonth(),
                req.payer(), req.way(), req.note(), req.lines()));
        seen.add(anchor.getCode());
    }

    private static void addItems(List<SettleResubmitItemRequest> rawItems, List<SettleApplyEntity> rows,
            List<SettleResubmitItemRequest> out, Set<String> seen) {
        if (rawItems == null) {
            return;
        }
        for (SettleResubmitItemRequest raw : rawItems) {
            String id = raw == null ? "" : trim(raw.id());
            if (!hasText(id) || !seen.add(id) || rowOf(rows, id) == null) {
                throw SettleErrorCode.FORM_INVALID.of();
            }
            out.add(new SettleResubmitItemRequest(id, raw.month(), raw.payMonth(), raw.payer(),
                    raw.way(), raw.note(), raw.lines()));
        }
    }

    private void check(SettleResubmitItemRequest edit, SettleApplyEntity row) {
        checkHeader(edit);
        if (!SettleLineGate.linesOk(edit.lines())) {
            throw SettleErrorCode.LINE_QTY_ALL_ZERO.of();
        }
        SettleLineGate.requirePositiveLinesPriced(edit.lines());
        pricingGate.requireLineCombos(row.getProjectId(), row.getSupplierId(), edit.lines());
    }

    /** 表头必填/月份格式 YYYY-MM/付款月不早于结算周期 */
    private static void checkHeader(SettleResubmitItemRequest edit) {
        String period = trim(edit.month());
        String payMonth = trim(edit.payMonth());
        if (!hasText(period) || !hasText(payMonth) || trim(edit.payer()).isEmpty()
                || !SettleMapping.monthOk(period) || !SettleMapping.monthOk(payMonth)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        if (!SettleMapping.payMonthOk(period, payMonth)) {
            throw SettleErrorCode.PAY_MONTH_EARLIER.of();
        }
    }

    private static SettleApplyEntity rowOf(List<SettleApplyEntity> rows, String code) {
        return rows.stream().filter(r -> code.equals(r.getCode())).findFirst().orElse(null);
    }

    private static boolean hasFlatEdit(SettleResubmitRequest req) {
        return req.month() != null || req.payMonth() != null || req.payer() != null
                || req.way() != null || req.note() != null || req.lines() != null;
    }
}
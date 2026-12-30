package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 发起口 ext 必填 presence 闸单源 (补卡 V145 / 调班断链修复刀 2026-12-03 自 ApprovalFactory
 * 抽出防超 300 行): 本域只闸「有」不闸「对」—— 值域闸在各自 Validator
 * (补卡 ApprovalPatchCardRuleValidator / 调班 ApprovalAttendanceRuleValidator),
 * 班次存在性闸在 attendance 回写侧 exchangeShift。缺项拒因带字段名 (APR-1082 / APR-1150)。
 */
public final class ApprovalExtRequiredSupport {

    private ApprovalExtRequiredSupport() {
    }

    /** 按型闸 ext 必填键 (非补卡/调班型直接放行; 补卡 stageNo 可空默认 1, 卡类型服务端推导不收) */
    public static void require(ApprovalFormEntity f, ApprovalApplyRequest req) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(f.getFormType());
        if (type == ApprovalTypeEnum.PATCH_CARD) {
            requireKeys(req, ApprovalErrorCode.PATCH_CARD_EXT_INVALID,
                    ApprovalConstants.NODE_KEY_WORK_DATE, ApprovalConstants.NODE_KEY_PUNCHED_AT);
        } else if (type == ApprovalTypeEnum.SHIFT_EXCHANGE) {
            requireKeys(req, ApprovalErrorCode.SHIFT_EXCHANGE_EXT_INVALID,
                    ApprovalConstants.NODE_KEY_WORK_DATE, ApprovalConstants.NODE_KEY_TARGET_SHIFT_ID);
        }
    }

    private static void requireKeys(ApprovalApplyRequest req, ApprovalErrorCode code, String... keys) {
        Map<String, Object> ext = OaTexts.hasText(req.ext()) ? OaJsonb.readMap(req.ext()) : Map.of();
        List<String> missing = new ArrayList<>();
        for (String key : keys) {
            if (!ext.containsKey(key) || ext.get(key) == null
                    || !OaTexts.hasText(String.valueOf(ext.get(key)))) {
                missing.add(key);
            }
        }
        if (!missing.isEmpty()) {
            throw code.of(String.join(ApprovalConstants.COMMA, missing));
        }
    }
}
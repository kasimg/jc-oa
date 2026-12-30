package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户结算期统一业务留痕写出 (ticket 03): 保存/更正与业务数据同事务提交, 历史只追加。
 * 单据类型 customer_settlement; 归属月改月前后值、原因同时保留, 原月与新月均可在时间线追溯。
 */
@Component
@RequiredArgsConstructor
public class SettleCustomerTrailWriter {

    private final BizTrailWriteService trailWrite;

    public void record(Long docId, int version, String projectCode, String projectName,
            LocalDate occurredOn, String action, String reason,
            List<TrailFieldChangeInput> changes) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        TrailDocumentInput doc = new TrailDocumentInput(TrailDocTypeEnum.CUSTOMER_SETTLEMENT.code(),
                docId, "CS-" + docId, version, OaTexts.text(projectCode),
                OaTexts.text(projectName), "", "");
        trailWrite.recordFieldChange(new TrailChangesInput(doc, occurredOn, action,
                TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }
}

package com.jc.oa.inquiry.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.mapping.InquiryMapping;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper.ProjectRefRow;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 询报价记录统一业务留痕写出 (ADR 0008 价格变动前后值/生效时间/操作人/原因):
 * 编辑字段变更与状态流转 (未成交/关联项目) 与业务数据同事务提交, 历史只追加.
 */
@Component
@RequiredArgsConstructor
public class InquiryTrailWriter {

    private final BizTrailWriteService trailWrite;

    public void recordChanges(InquiryQuoteEntity saved, ProjectRefRow project,
            List<TrailFieldChangeInput> changes, String reason) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        trailWrite.recordFieldChange(new TrailChangesInput(document(saved, project), saved.getBizDate(),
                TrailActionEnum.UPDATE.code(), TrailActorInput.currentUser(), OaTexts.trim(reason), changes));
    }

    public void recordStatus(InquiryQuoteEntity saved, ProjectRefRow project, String fromStatus,
            String toStatus, TrailActionEnum action, String reason) {
        trailWrite.recordStatusChange(new TrailStatusInput(document(saved, project), saved.getBizDate(),
                action.code(), TrailActorInput.currentUser(), OaTexts.trim(reason), fromStatus, toStatus));
    }

    private static TrailDocumentInput document(InquiryQuoteEntity saved, ProjectRefRow project) {
        return new TrailDocumentInput(TrailDocTypeEnum.INQUIRY_QUOTE.code(), saved.getId(),
                InquiryMapping.code(saved.getId()), saved.getVersion(),
                project == null ? "" : OaTexts.trim(project.code()),
                project == null ? "" : OaTexts.trim(project.name()), "", "");
    }
}

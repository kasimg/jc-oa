package com.jc.oa.inquiry.service;

import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.inquiry.dto.InquiryLinkRequest;
import com.jc.oa.inquiry.dto.InquiryLostRequest;
import com.jc.oa.inquiry.dto.InquirySaveRequest;
import com.jc.oa.inquiry.dto.InquiryView;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.service.PricingHistoryWriter;
import com.jc.oa.inquiry.enums.InquiryStatusEnum;
import com.jc.oa.inquiry.factory.InquiryFactory;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper.ProjectRefRow;
import com.jc.oa.inquiry.mapper.InquiryQuoteMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 询报价写服务: 独立新建/编辑 (价格前后值留痕)、标记未成交 (可选原因)、
 * 成交立项后按项目编号关联目标项目; 不写任何应收应付/经营金额表.
 */
@Transactional
@Service
@RequiredArgsConstructor
public class InquiryWriteService {

    private final InquiryQuoteMapper mapper;
    private final InquiryValidator validator;
    private final InquiryFactory factory;
    private final InquiryQueryService queryService;
    private final InquiryTrailWriter trailWriter;
    private final PricingHistoryWriter historyWriter;

    /** 新建/编辑询报价记录 (id 缺省新建; 有 id 全量覆盖表单面并记录变更留痕) */
    public InquiryView save(InquirySaveRequest req) {
        InquiryQuoteEntity current = validator.requireOptionalExisting(req == null ? null : req.id());
        InquiryValidator.Form form = validator.normalizeSave(req);
        if (current == null) {
            InquiryQuoteEntity entity = factory.created(form);
            mapper.insert(entity);
            historyWriter.recordInquiry(historyOf(entity, null, form.reason(), "CREATE"));
            return queryService.viewOf(entity.getId());
        }
        java.math.BigDecimal oldPrice = current.getQuotePrice();
        List<TrailFieldChangeInput> changes = factory.apply(current, form);
        if (changes.isEmpty()) {
            return queryService.viewOf(current.getId());
        }
        mapper.updateById(current);
        trailWriter.recordChanges(current, queryService.projectRefOf(current.getProjectId()),
                changes, form.reason());
        historyWriter.recordInquiry(historyOf(current, oldPrice, form.reason(), "UPDATE"));
        return queryService.viewOf(current.getId());
    }

    /** 标记未成交并保留 (原因可选); 已成交记录不可标记未成交 */
    public InquiryView markLost(InquiryLostRequest req) {
        InquiryQuoteEntity current = validator.requireExisting(req == null ? null : req.id());
        validator.requireLostAllowed(current);
        String reason = validator.lostReason(req == null ? null : req.reason());
        java.math.BigDecimal oldPrice = current.getQuotePrice();
        String from = InquiryStatusEnum.textOf(current.getStatus());
        current.setStatus(InquiryStatusEnum.LOST.code());
        current.setLostReason(reason);
        current.setVersion(nextVersion(current));
        mapper.updateById(current);
        trailWriter.recordStatus(current, queryService.projectRefOf(current.getProjectId()), from,
                InquiryStatusEnum.LOST.text(), TrailActionEnum.LOSE, reason);
        historyWriter.recordInquiry(historyOf(current, oldPrice, reason, "LOSE"));
        return queryService.viewOf(current.getId());
    }

    /** 成交立项后按项目编号关联目标项目 (一次关联, 未成交/已关联不可再关联) */
    public InquiryView link(InquiryLinkRequest req) {
        InquiryQuoteEntity current = validator.requireExisting(req == null ? null : req.id());
        validator.requireLinkAllowed(current);
        ProjectRefRow project = validator.requireProject(req.projectCode());
        java.math.BigDecimal oldPrice = current.getQuotePrice();
        String from = InquiryStatusEnum.textOf(current.getStatus());
        current.setProjectId(project.id());
        current.setStatus(InquiryStatusEnum.WON.code());
        current.setVersion(nextVersion(current));
        mapper.updateById(current);
        trailWriter.recordStatus(current, project, from, InquiryStatusEnum.WON.text(),
                TrailActionEnum.LINK_PROJECT, "");
        historyWriter.recordInquiry(historyOf(current, oldPrice, "", "LINK_PROJECT"));
        return queryService.viewOf(current.getId());
    }

    private static int nextVersion(InquiryQuoteEntity current) {
        return (current.getVersion() == null ? 1 : current.getVersion()) + 1;
    }

    private static PricingHistoryInput.Inquiry historyOf(InquiryQuoteEntity e, java.math.BigDecimal oldPrice,
            String reason, String action) {
        return new PricingHistoryInput.Inquiry(e.getId(), e.getVersion(), e.getCustomerId(),
                e.getCustomerName(), e.getBizDate(), e.getStage(), e.getDataType(), e.getUnit(), e.getQueue(),
                e.getQuotePrice(), e.getQuoteAmount(), e.getConditions(), e.getRawNote(), e.getSource(),
                e.getStatus(), e.getProjectId(), e.getLostReason(), e.getAttachments(), action, reason,
                oldPrice);
    }
}

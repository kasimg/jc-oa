package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.dto.ArInvoiceAttachmentView;
import com.jc.oa.ar.dto.ArInvoiceExtrasView;
import com.jc.oa.ar.dto.ArInvoiceLinkView;
import com.jc.oa.ar.dto.ArInvoiceSourceView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 发票读侧附件面装载 (ticket 04): 关联结算期 (含关联金额快照与当前金额)、OCR 原件/原值/确认值/差异、
 * 开票生成的应收单与回款差异。批量一次查; 供发票行视图与后续台账/异常票复用。
 */
@Transactional(readOnly = true)
@Component
@RequiredArgsConstructor
public class ArInvoiceDetailSupport {

    private final ArRefMapper refMapper;
    private final FinReceivableMapper receivableMapper;
    private final BizTrailQueryService trailQuery;

    /** 装载发票集合的附加面 */
    public ArInvoiceExtrasView load(List<FinInvoiceEntity> invoices) {
        List<Long> ids = invoices.stream().map(FinInvoiceEntity::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return ArInvoiceExtrasView.empty();
        }
        Map<Long, List<ArInvoiceLinkView>> links = new LinkedHashMap<>();
        Map<Long, BigDecimal> totals = new LinkedHashMap<>();
        for (ArRefMapper.InvoiceLinkRef ref : refMapper.linksForInvoices(ids)) {
            links.computeIfAbsent(ref.invoiceId(), k -> new ArrayList<>()).add(new ArInvoiceLinkView(
                    OaTexts.text(ref.settleId()), OaTexts.text(ref.period()),
                    ArMapping.date(ref.startOn()), ArMapping.date(ref.endOn()),
                    ArMapping.moneyOut(ref.linkAmount()), ArMapping.moneyOut(ref.settleAmount())));
            totals.merge(ref.invoiceId(), OaTexts.nvl(ref.linkAmount()), BigDecimal::add);
        }
        Map<Long, String> linkedAmounts = new LinkedHashMap<>();
        for (Long id : ids) {
            linkedAmounts.put(id, OaMoneyUtils.moneyText(totals.getOrDefault(id, BigDecimal.ZERO)));
        }
        Map<Long, ArInvoiceSourceView> sources = new LinkedHashMap<>();
        for (BizTrailQueryService.LatestSource row : trailQuery
                .latestSources(TrailDocTypeEnum.SALES_INVOICE.code(), ids)) {
            sources.put(row.docId(), sourceView(row.source()));
        }
        Map<Long, ArInvoiceExtrasView.Receipt> receivables = new LinkedHashMap<>();
        for (FinReceivableEntity ar : receivableMapper.selectList(
                Wrappers.<FinReceivableEntity>lambdaQuery()
                        .in(FinReceivableEntity::getInvoiceId, ids)
                        .orderByAsc(FinReceivableEntity::getId))) {
            receivables.putIfAbsent(ar.getInvoiceId(), new ArInvoiceExtrasView.Receipt(
                    ar.getCode(), ar.getStatus(), ar.getReceivedOn(), ar.getAmount()));
        }
        return new ArInvoiceExtrasView(links, linkedAmounts, sources, receivables);
    }

    private static ArInvoiceSourceView sourceView(TimelineRowView.SourceView src) {
        List<ArInvoiceAttachmentView> files = new ArrayList<>();
        if (src.attachments() != null) {
            for (TimelineRowView.AttachmentView a : src.attachments()) {
                files.add(new ArInvoiceAttachmentView(a.id(), a.name(), a.size(), a.type(), a.path()));
            }
        }
        return new ArInvoiceSourceView(files, src.ocrRaw(), src.confirmed(), src.diff());
    }
}

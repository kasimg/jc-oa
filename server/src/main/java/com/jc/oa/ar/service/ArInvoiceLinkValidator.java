package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinInvoiceSettleLinkEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinInvoiceSettleLinkMapper;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 发票↔客户结算期关联规则闸 (ticket 04): 仅销项发票可关联; 结算期必须存在且与发票同客户同项目;
 * 同一笔结算期至多关联一张有效发票 (预查 + 唯一索引 DupKeyGuard 兜并发抢占);
 * 自动记录该笔结算期的全部含税金额 (link_amount 保留供以后拆票)。
 */
@Component
@RequiredArgsConstructor
public class ArInvoiceLinkValidator {

    private final ArRefMapper refMapper;
    private final FinInvoiceSettleLinkMapper linkMapper;

    /** 校验通过的关联项 (结算期 id + 关联时全额含税金额) */
    public record LinkInput(Long settleId, BigDecimal amount) {
    }

    /** 开票登记时 (发票尚未落库) 校验关联: 仅销项; 按项目/客户归属与占用预检 */
    public List<LinkInput> validateForSales(Long projectId, Long customerId, List<String> settleIds) {
        return resolve(projectId, customerId, settleIds);
    }

    /** 已落库发票补关联校验: 仅销项发票 */
    public List<LinkInput> validate(FinInvoiceEntity invoice, List<String> settleIds) {
        if (!Integer.valueOf(1).equals(invoice.getDirection())) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return resolve(invoice.getProjectId(), invoice.getCustomerId(), settleIds);
    }

    /** 解除关联原因必填 (留痕入统一业务时间线) */
    public void validateUnlinkReason(String reason) {
        if (!OaTexts.hasText(reason)) {
            throw ArErrorCode.FORM_INVALID.of();
        }
    }

    /** 解除关联校验: 仅销项发票且须给出有效结算期 id 集 (未关联由删除行数校验 AR-0017) */
    public List<Long> validateUnlink(FinInvoiceEntity invoice, List<String> settleIds) {
        if (!Integer.valueOf(1).equals(invoice.getDirection())
                || settleIds == null || settleIds.isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        List<Long> out = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        for (String raw : settleIds) {
            Long id = OaTexts.longOr(trim(raw), null);
            if (id == null || !seen.add(id)) {
                throw ArErrorCode.SETTLE_NOT_LINKED.of();
            }
            out.add(id);
        }
        return out;
    }

    /** 解除关联删除行数校验 (0 行 = 该结算期未关联本票 → AR-0017) */
    public void requireRemoved(int removed) {
        if (removed <= 0) {
            throw ArErrorCode.SETTLE_NOT_LINKED.of();
        }
    }

    private List<LinkInput> resolve(Long projectId, Long customerId, List<String> settleIds) {
        if (settleIds == null || settleIds.isEmpty() || projectId == null || customerId == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        lockSettles(settleIds);
        List<LinkInput> out = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        for (String raw : settleIds) {
            out.add(resolveOne(projectId, customerId, seen, raw));
        }
        return out;
    }

    /** 目标客户结算行按 id 升序加数据库行锁 (与客户结算更正串行) */
    private void lockSettles(List<String> settleIds) {
        settleIds.stream().map(raw -> OaTexts.longOr(trim(raw), null))
                .filter(Objects::nonNull).distinct().sorted().forEach(refMapper::lockSettlePeriod);
    }

    private LinkInput resolveOne(Long projectId, Long customerId, Set<Long> seen, String raw) {
        Long id = OaTexts.longOr(trim(raw), null);
        if (id == null) {
            throw ArErrorCode.SETTLE_MISMATCH.of();
        }
        if (!seen.add(id)) {
            throw ArErrorCode.SETTLE_ALREADY_LINKED.of();
        }
        ArRefMapper.SettlePeriodRef period = refMapper.settlePeriodById(id);
        requirePeriod(period, projectId, customerId);
        if (linkMapper.selectCount(Wrappers.<FinInvoiceSettleLinkEntity>lambdaQuery()
                .eq(FinInvoiceSettleLinkEntity::getSettleCustomerId, id)) > 0) {
            throw ArErrorCode.SETTLE_ALREADY_LINKED.of();
        }
        return new LinkInput(id, OaMoneyUtils.cents(period.amountTotal()));
    }

    private static void requirePeriod(ArRefMapper.SettlePeriodRef period, Long projectId, Long customerId) {
        if (period == null || !Objects.equals(period.projectId(), projectId)
                || (period.customerId() != null && !period.customerId().equals(customerId))) {
            throw ArErrorCode.SETTLE_MISMATCH.of();
        }
    }
}

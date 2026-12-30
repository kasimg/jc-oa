package com.jc.oa.pricinghistory.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryConditionView;
import com.jc.oa.pricinghistory.dto.PricingHistoryQuery;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryMapper;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 历史计价台账读服务: 按项目/客户/供应商/时间区间/数据类型/计价单位/计价条件检索,
 * 行内按角色收窄客户侧记录 (项目经理及无客户侧权限角色仅见执行侧), 字段级脱敏由 ReadGate/Jackson 链承载.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PricingHistoryQueryService {

    private final PricingHistoryMapper mapper;

    public List<PricingHistoryView> list(PricingHistoryQuery query, RoleView role) {
        PricingHistoryQuery q = query == null
                ? new PricingHistoryQuery(null, null, null, null, null, null, null, null, null, null,
                        null, null)
                : query;
        boolean customerSide = canViewCustomerSide(role);
        LocalDate from = OaTime.parseDate(q.from());
        LocalDate to = OaTime.parseDate(q.to());
        List<PricingHistoryView> out = new ArrayList<>();
        List<PricingHistoryEntity> entities = mapper.selectList(Wrappers.<PricingHistoryEntity>lambdaQuery()
                .orderByDesc(PricingHistoryEntity::getId));
        for (PricingHistoryEntity entity : entities) {
            if (isSettleApplyDraft(entity)) {
                continue;
            }
            PricingHistoryView view = PricingHistoryMapping.view(entity);
            if (visibleSide(view, q.side(), customerSide) && matches(view, q, from, to)) {
                out.add(view);
            }
        }
        return out;
    }

    /** 过滤存量结算申请草稿台账行 (ADR-0022: 直接保存草稿与撤回回草稿不对外暴露) */
    private static boolean isSettleApplyDraft(PricingHistoryEntity entity) {
        if (!PricingHistoryConstants.DOC_SETTLE_APPLY.equals(entity.getSourceDocKind())) {
            return false;
        }
        Map<String, Object> snap = OaJsonb.readMap(entity.getSnapshot());
        Object status = snap.get("status");
        if (status != null && "0".equals(OaTexts.trim(String.valueOf(status)))) {
            return true;
        }
        Object event = snap.get("event");
        return event != null && PricingHistoryConstants.EVENT_CREATE.equalsIgnoreCase(
                OaTexts.trim(String.valueOf(event)));
    }

    /** 客户侧 (承接单价/客户结算价/询报价) 仅对商务/财务/管理员/总监基线可见; 项目经理等只看执行侧 */
    public static boolean canViewCustomerSide(RoleView role) {
        if (role == null || role.supplierSession()) {
            return false;
        }
        if (PermissionConstants.ADMIN.equals(role.base())) {
            return true;
        }
        return PricingHistoryConstants.CUSTOMER_SIDE_BASES.contains(role.base());
    }

    private static boolean visibleSide(PricingHistoryView view, String requestedSide, boolean customerSide) {
        if (!customerSide && !PricingHistoryConstants.SIDE_EXECUTION.equals(view.side())) {
            return false;
        }
        String side = OaTexts.trim(requestedSide);
        return !OaTexts.hasText(side) || side.equals(view.side());
    }

    private static boolean matches(PricingHistoryView view, PricingHistoryQuery q, LocalDate from,
            LocalDate to) {
        return matchesId(view, q.id())
                && matchesExact(view.customerPricingId(), q.customerPricingId())
                && matchesExact(view.executionDetailId(), q.executionDetailId())
                && matchesSide(view, q.entryKind())
                && matchesProject(view, q.project())
                && matchesCustomer(view, q.customer())
                && matchesSupplier(view, q.supplier())
                && matchesBase(view, q.base())
                && matchesDate(view, from, to)
                && matchesExact(view.dataType(), q.dataType())
                && matchesExact(view.unit(), q.unit())
                && matchesCondition(view.conditions(), q.condition());
    }

    private static boolean matchesId(PricingHistoryView view, String id) {
        String text = OaTexts.trim(id);
        return !OaTexts.hasText(text) || text.equals(view.id());
    }

    private static boolean matchesSide(PricingHistoryView view, String entryKind) {
        String text = OaTexts.trim(entryKind);
        return !OaTexts.hasText(text) || text.equals(view.entryKind());
    }

    private static boolean matchesProject(PricingHistoryView view, String project) {
        String text = OaTexts.trim(project);
        if (!OaTexts.hasText(text)) {
            return true;
        }
        return text.equals(OaTexts.trim(view.projectCode()))
                || OaTexts.text(view.projectName()).contains(text);
    }

    private static boolean matchesCustomer(PricingHistoryView view, String customer) {
        String text = OaTexts.trim(customer);
        if (!OaTexts.hasText(text)) {
            return true;
        }
        return text.equals(OaTexts.trim(view.customerId()))
                || OaTexts.text(view.customerName()).contains(text)
                || (PricingHistoryConstants.SIDE_CUSTOMER.equals(view.side())
                        && OaTexts.text(view.counterpartyName()).contains(text));
    }

    private static boolean matchesSupplier(PricingHistoryView view, String supplier) {
        String text = OaTexts.trim(supplier);
        if (!OaTexts.hasText(text)) {
            return true;
        }
        return text.equals(OaTexts.trim(view.supplierId()))
                || OaTexts.text(view.supplierName()).contains(text)
                || (!OaTexts.hasText(view.baseId()) && OaTexts.text(view.counterpartyName()).contains(text));
    }

    private static boolean matchesBase(PricingHistoryView view, String base) {
        String text = OaTexts.trim(base);
        if (!OaTexts.hasText(text)) {
            return true;
        }
        return text.equals(OaTexts.trim(view.baseId()))
                || OaTexts.text(view.baseName()).contains(text);
    }

    private static boolean matchesDate(PricingHistoryView view, LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            return true;
        }
        LocalDate date = OaTime.parseDate(view.bizDate());
        if (date == null) {
            return false;
        }
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }

    private static boolean matchesExact(String value, String filter) {
        String text = OaTexts.trim(filter);
        return !OaTexts.hasText(text) || text.equals(OaTexts.trim(value));
    }

    private static boolean matchesCondition(List<PricingHistoryConditionView> conditions, String condition) {
        String text = OaTexts.trim(condition);
        if (!OaTexts.hasText(text)) {
            return true;
        }
        if (conditions == null) {
            return false;
        }
        for (PricingHistoryConditionView item : conditions) {
            if (OaTexts.text(item.name()).contains(text) || OaTexts.text(item.value()).contains(text)) {
                return true;
            }
        }
        return false;
    }
}

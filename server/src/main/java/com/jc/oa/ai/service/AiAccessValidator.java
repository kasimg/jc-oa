package com.jc.oa.ai.service;

import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.mapper.AiCustomerRefMapper.CustomerRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 口读键过闸 (权限同源): 授权只经 {@link ReadGate} 窄化链与页签权限点, 不在 service 手判 role/base 名单;
 * 整键不发 (不可读) 一律 {@code AI-0008} → HTTP 403 FORBIDDEN。
 */
@Component
@RequiredArgsConstructor
public class AiAccessValidator {

    private static final String CUSTOMER_TAB_ALL_POINT = "act:customer.tab.all";
    private static final String CUSTOMER_TAB_BIZ_POINT = "act:customer.tab.biz";

    private final ReadGate readGate;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;

    /** rows 过 readKey 窄化链; 整键不发 (不可读) 抛 AI-0008, 可读原样返回 */
    @SuppressWarnings("unchecked")
    public <T> T readable(String readKey, T rows) {
        Object narrowed = readGate.page(readKey, rows, roleViews.current(), (r, hidden) -> r);
        if (narrowed == null) {
            throw AiErrorCode.FORBIDDEN.of();
        }
        return (T) narrowed;
    }

    /** rows 过 readKey 窄化链, 返回可见行列表; 整键不发/空 → 空表 (不抛 403, 供可见集判定) */
    @SuppressWarnings("unchecked")
    public <T> List<T> visibleList(String readKey, List<T> rows) {
        if (rows == null) {
            return List.of();
        }
        Object narrowed = readGate.page(readKey, rows, roleViews.current(), (r, hidden) -> r);
        return narrowed == null ? List.of() : (List<T>) narrowed;
    }

    /**
     * ADR 0027 客户读口同源收口: 经 ReadGate (拦 supplier) + 校验 act:customer.tab.all / act:customer.tab.biz;
     * 两签均无时抛 AI-0008 (403 FORBIDDEN)。
     */
    public List<CustomerRow> readableCustomers(List<CustomerRow> rows) {
        List<CustomerRow> gated = readable(BootstrapKeys.CUSTOMERS, rows);
        return filterByCustomerTabs(gated, true);
    }

    /**
     * ADR 0027 客户可见集收口 (供校验器用, 不抛 403): 经 ReadGate + act:customer.tab.all / act:customer.tab.biz;
     * 两签均无返回空表。
     */
    public List<CustomerRow> visibleCustomers(List<CustomerRow> rows) {
        List<CustomerRow> gated = visibleList(BootstrapKeys.CUSTOMERS, rows);
        return filterByCustomerTabs(gated, false);
    }

    private List<CustomerRow> filterByCustomerTabs(List<CustomerRow> rows, boolean throwOnNoPoint) {
        if (pointGate.holds(CUSTOMER_TAB_ALL_POINT)) {
            return rows;
        }
        if (pointGate.holds(CUSTOMER_TAB_BIZ_POINT)) {
            String nick = roleViews.current().nickname();
            if (!OaTexts.hasText(nick)) {
                return List.of();
            }
            String needle = "\"" + nick.replace("\"", "\\\"") + "\"";
            return rows.stream()
                    .filter(r -> nick.equals(r.bizOwner())
                            || (r.bizOwners() != null && r.bizOwners().contains(needle)))
                    .toList();
        }
        if (throwOnNoPoint) {
            throw AiErrorCode.FORBIDDEN.of();
        }
        return List.of();
    }
}

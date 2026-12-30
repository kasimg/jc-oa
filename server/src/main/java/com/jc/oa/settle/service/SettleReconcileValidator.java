package com.jc.oa.settle.service;

import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.service.ProjectForecastQueryService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目月度对账台账读口入参校验 (ticket 08): 期间/月份格式非法、起止倒挂、项目缺失一律 STL-0005。
 */
@Component
@RequiredArgsConstructor
public class SettleReconcileValidator {

    private final ProjectForecastQueryService forecastQuery;

    /** 台账列表期间: month 优先, 否则 from/to 补齐, 缺省当月; 非法 STL-0005 */
    public SettlePayableSupport.PeriodRange period(String from, String to, String month) {
        return SettlePayableSupport.period(from, to, month);
    }

    /** 下钻月份必填且 YYYY-MM */
    public String month(String raw) {
        String month = OaTexts.trim(raw);
        if (!SettleMapping.monthOk(month)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return month;
    }

    /** 下钻项目编号必填 */
    public String project(String raw) {
        String project = OaTexts.trim(raw);
        if (project.isEmpty()) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return project;
    }

    public String clean(String raw) {
        return OaTexts.trim(raw);
    }

    /** 经营核算状态筛选: 命中项目编号集; 空返回 null, 非法 STL-0005 */
    public Set<String> stateProjects(String accountingStateRaw) {
        String state = OaTexts.trim(accountingStateRaw);
        if (state.isEmpty()) {
            return null;
        }
        if (!SettleOperatingConstants.ACCOUNTING_STATES.contains(state)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (ProjectForecastRowView row : forecastQuery.rows(null)) {
            if (state.equals(row.accountingState())) {
                out.add(OaTexts.text(row.project()));
            }
        }
        return out;
    }

    /** 对账看板导出角色闸: 未解析身份或供应商会话一律 AUTH-403 */
    public RoleView exportRole(RoleView role) {
        if (role == null || role.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return role;
    }

    /** 台账读闸未放行 (整键不发) 时导出同样 AUTH-403, 防受限数据落盘 */
    public <T> T exportLedgerRead(T ledger) {
        if (ledger == null) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return ledger;
    }
}

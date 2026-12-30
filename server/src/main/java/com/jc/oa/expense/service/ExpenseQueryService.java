package com.jc.oa.expense.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.dto.ExpenseLogView;
import com.jc.oa.expense.dto.ExpenseRowView;
import com.jc.oa.expense.dto.ExpenseVoucherView;
import com.jc.oa.expense.entity.ExpenseEntity;
import com.jc.oa.expense.entity.ExpenseLogEntity;
import com.jc.oa.expense.entity.ExpenseVoucherEntity;
import com.jc.oa.expense.mapper.ExpenseLogMapper;
import com.jc.oa.expense.mapper.ExpenseMapper;
import com.jc.oa.expense.mapper.ExpenseRefMapper;
import com.jc.oa.expense.mapper.ExpenseVoucherMapper;
import com.jc.oa.expense.mapping.ExpenseMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 费用读服务 (GET /api/expenses): 行内含类别/归属项目/费用归属月/金额/实际收付/凭证/留痕快照;
 * 支持 kind/project/month 过滤; 待归属与公共费用项目字段为空, 在列表中独立列示.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ExpenseQueryService {

    private static final String FLOW_CODE_FMT = "BF-%03d";

    private final ExpenseMapper expenseMapper;
    private final ExpenseLogMapper logMapper;
    private final ExpenseVoucherMapper voucherMapper;
    private final ExpenseRefMapper refMapper;

    /** 费用行集 (kind 接受码或展示词; 非项目费用不会命中 project 过滤) */
    public List<ExpenseRowView> rows(String kindRaw, String projectRaw, String monthRaw) {
        LambdaQueryWrapper<ExpenseEntity> w = Wrappers.lambdaQuery();
        if (OaTexts.hasText(kindRaw)) {
            String kind = ExpenseMapping.kindCode(kindRaw);
            if (!OaTexts.hasText(kind)) {
                return List.of();
            }
            w.eq(ExpenseEntity::getKind, kind);
        }
        if (OaTexts.hasText(monthRaw)) {
            w.eq(ExpenseEntity::getAttributionMonth, OaTexts.trim(monthRaw));
        }
        if (OaTexts.hasText(projectRaw)) {
            ExpenseRefMapper.ProjectRef p = refMapper.projectByCode(OaTexts.trim(projectRaw));
            if (p == null || p.pid() == null) {
                return List.of();
            }
            w.eq(ExpenseEntity::getProjectId, p.pid());
        }
        w.orderByDesc(ExpenseEntity::getId);
        return build(expenseMapper.selectList(w));
    }

    /** 单条回读 (写端点写后同形行) */
    public ExpenseRowView view(ExpenseEntity e) {
        return build(List.of(e)).get(0);
    }

    private List<ExpenseRowView> build(List<ExpenseEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(ExpenseEntity::getId).toList();
        Map<Long, List<ExpenseLogEntity>> logs = logsOf(ids);
        Map<Long, List<ExpenseVoucherEntity>> vouchers = vouchersOf(ids);
        Map<String, List<ExpenseRefMapper.FlowLinkRef>> flows = flowsOf(rows);
        List<ExpenseRowView> out = new ArrayList<>(rows.size());
        for (ExpenseEntity e : rows) {
            out.add(viewOf(e, logs.getOrDefault(e.getId(), List.of()),
                    vouchers.getOrDefault(e.getId(), List.of()),
                    flows.getOrDefault(e.getCode(), List.of())));
        }
        return out;
    }

    private Map<Long, List<ExpenseLogEntity>> logsOf(List<Long> ids) {
        Map<Long, List<ExpenseLogEntity>> out = new LinkedHashMap<>();
        for (ExpenseLogEntity log : logMapper.selectList(Wrappers.<ExpenseLogEntity>lambdaQuery()
                .in(ExpenseLogEntity::getExpenseId, ids).orderByAsc(ExpenseLogEntity::getId))) {
            out.computeIfAbsent(log.getExpenseId(), k -> new ArrayList<>()).add(log);
        }
        return out;
    }

    private Map<Long, List<ExpenseVoucherEntity>> vouchersOf(List<Long> ids) {
        Map<Long, List<ExpenseVoucherEntity>> out = new LinkedHashMap<>();
        for (ExpenseVoucherEntity v : voucherMapper.selectList(Wrappers.<ExpenseVoucherEntity>lambdaQuery()
                .in(ExpenseVoucherEntity::getExpenseId, ids).orderByAsc(ExpenseVoucherEntity::getId))) {
            out.computeIfAbsent(v.getExpenseId(), k -> new ArrayList<>()).add(v);
        }
        return out;
    }

    private Map<String, List<ExpenseRefMapper.FlowLinkRef>> flowsOf(List<ExpenseEntity> rows) {
        Map<String, List<ExpenseRefMapper.FlowLinkRef>> out = new LinkedHashMap<>();
        for (ExpenseRefMapper.FlowLinkRef f : refMapper.flowLinks()) {
            out.computeIfAbsent(OaTexts.text(f.docCode()), k -> new ArrayList<>()).add(f);
        }
        return out;
    }

    private ExpenseRowView viewOf(ExpenseEntity e, List<ExpenseLogEntity> logs,
            List<ExpenseVoucherEntity> vouchers, List<ExpenseRefMapper.FlowLinkRef> flows) {
        List<ExpenseVoucherView> vs = new ArrayList<>();
        for (ExpenseVoucherEntity v : vouchers) {
            vs.add(new ExpenseVoucherView(v.getId(), v.getVoucherType(),
                    ExpenseMapping.voucherTypeText(v.getVoucherType()), OaTexts.text(v.getVoucherRef()),
                    ExpenseMapping.money(v.getAmount()), OaTexts.text(v.getNote())));
        }
        for (ExpenseRefMapper.FlowLinkRef f : flows) {
            vs.add(new ExpenseVoucherView(null, ExpenseConstants.VOUCHER_BANK_FLOW,
                    ExpenseMapping.voucherTypeText(ExpenseConstants.VOUCHER_BANK_FLOW),
                    String.format(FLOW_CODE_FMT, f.flowId()), ExpenseMapping.money(f.amount()),
                    ExpenseMapping.date(f.tradeDate())));
        }
        List<ExpenseLogView> ls = logs.stream().map(this::logView).toList();
        return new ExpenseRowView(e.getCode(), ExpenseMapping.kindText(e.getKind()),
                OaTexts.text(e.getKind()), OaTexts.text(e.getProjectCode()),
                OaTexts.text(e.getProjectName()), OaTexts.text(e.getAttributionMonth()),
                ExpenseMapping.date(e.getOccurredOn()), ExpenseMapping.money(e.getAmount()),
                OaTexts.text(e.getCategory()), OaTexts.text(e.getPayee()), OaTexts.text(e.getRemark()),
                ExpenseMapping.date(e.getPaidOn()), ExpenseMapping.money(e.getPaidAmount()),
                e.getVersion() == null ? 1 : e.getVersion(), vs, ls);
    }

    private ExpenseLogView logView(ExpenseLogEntity l) {
        return new ExpenseLogView(l.getId(), ExpenseMapping.dateTime(l.getCreatedAt()),
                OaTexts.text(l.getAction()), ExpenseMapping.actionText(l.getAction()),
                OaTexts.text(l.getReason()), OaJsonb.readMap(l.getBeforeJson()),
                OaJsonb.readMap(l.getAfterJson()), OaTexts.text(l.getOperatorName()));
    }
}

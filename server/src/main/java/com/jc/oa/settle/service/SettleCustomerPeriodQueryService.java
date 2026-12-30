package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.SettleCustomerPeriodView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleCustomerHistoryRefMapper;
import com.jc.oa.settle.mapper.SettleCustomerLineMapper;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算期读服务 (ticket 03): 供客户结算视图与后续项目月度对账台账 (ticket 08/09) 复用。
 * 同一归属月可多期, 金额按归属月汇总; 未录入 entered=false 与已保存零元 (entered=true,total=0.00) 分开。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleCustomerPeriodQueryService {

    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerLineMapper lineMapper;
    private final SettleCustomerHistoryRefMapper historyMapper;
    private final SettleCustomerPeriodAssembler assembler;

    /** 某项目某归属月的有效结算期 (按起止日期升序, 存量缺日期排后) */
    public List<SettleCustomerEntity> headers(Long projectId, String month) {
        return customerMapper.selectList(Wrappers.<SettleCustomerEntity>lambdaQuery()
                .eq(SettleCustomerEntity::getProjectId, projectId)
                .eq(SettleCustomerEntity::getPeriod, month)
                .orderByAsc(SettleCustomerEntity::getStartOn)
                .orderByAsc(SettleCustomerEntity::getId));
    }

    /** 某项目全部有效结算期 (月份列表/汇总用) */
    public List<SettleCustomerEntity> allHeaders(Long projectId) {
        return customerMapper.selectList(Wrappers.<SettleCustomerEntity>lambdaQuery()
                .eq(SettleCustomerEntity::getProjectId, projectId)
                .orderByAsc(SettleCustomerEntity::getPeriod)
                .orderByAsc(SettleCustomerEntity::getStartOn)
                .orderByAsc(SettleCustomerEntity::getId));
    }

    /** 多期明细按头分组 (一次查, 每组按 sort_no/id 排好) */
    private Map<Long, List<SettleCustomerLineEntity>> linesByHeader(List<SettleCustomerEntity> headers) {
        Map<Long, List<SettleCustomerLineEntity>> out = new LinkedHashMap<>();
        if (headers == null || headers.isEmpty()) {
            return out;
        }
        List<Long> ids = headers.stream().map(SettleCustomerEntity::getId).toList();
        for (SettleCustomerLineEntity line : lineMapper.selectList(
                Wrappers.<SettleCustomerLineEntity>lambdaQuery()
                        .in(SettleCustomerLineEntity::getCustomerId, ids)
                        .orderByAsc(SettleCustomerLineEntity::getSortNo)
                        .orderByAsc(SettleCustomerLineEntity::getId))) {
            out.computeIfAbsent(line.getCustomerId(), k -> new ArrayList<>()).add(line);
        }
        return out;
    }

    /** 多期明细平铺 (客户结算聚合行按客户计价行合并用) */
    public List<SettleCustomerLineEntity> linesOf(List<SettleCustomerEntity> headers) {
        Map<Long, List<SettleCustomerLineEntity>> byHeader = linesByHeader(headers);
        List<SettleCustomerLineEntity> out = new ArrayList<>();
        for (SettleCustomerEntity head : headers) {
            out.addAll(byHeader.getOrDefault(head.getId(), List.of()));
        }
        return out;
    }

    /** 归属月金额合计 (逐期已入账金额相加) */
    public BigDecimal total(List<SettleCustomerEntity> headers) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleCustomerEntity head : headers) {
            total = total.add(OaTexts.nvl(head.getAmountTotal()));
        }
        return total;
    }

    /** 任一结算期存在待核实项 */
    public boolean needsVerify(List<SettleCustomerEntity> headers) {
        for (SettleCustomerEntity head : headers) {
            if (!SettleCustomerPeriodMapping.pendingVerify(head).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** 某项目某归属月逐笔结算期视图 (下钻) */
    public List<SettleCustomerPeriodView> periodViews(Long projectId, String month) {
        return periodViews(headers(projectId, month));
    }

    /** 已加载多期 → 视图列表 (供客户结算读口复用, 避免重复查库; 一次查齐各期更正历史) */
    public List<SettleCustomerPeriodView> periodViews(List<SettleCustomerEntity> headers) {
        Map<Long, List<SettleCustomerLineEntity>> byHeader = linesByHeader(headers);
        Map<Long, List<SettleCustomerHistoryRefMapper.TrailRow>> history = historyByHeader(headers);
        List<SettleCustomerPeriodView> out = new ArrayList<>();
        for (SettleCustomerEntity head : headers) {
            out.add(assembler.view(head, byHeader.getOrDefault(head.getId(), List.of()),
                    history.getOrDefault(head.getId(), List.of())));
        }
        return out;
    }

    /** 多期更正历史按头分组 (biz_trail_record 只读投影) */
    private Map<Long, List<SettleCustomerHistoryRefMapper.TrailRow>> historyByHeader(
            List<SettleCustomerEntity> headers) {
        Map<Long, List<SettleCustomerHistoryRefMapper.TrailRow>> out = new LinkedHashMap<>();
        if (headers == null || headers.isEmpty()) {
            return out;
        }
        List<Long> ids = headers.stream().map(SettleCustomerEntity::getId).toList();
        for (SettleCustomerHistoryRefMapper.TrailRow row : historyMapper.history(ids)) {
            out.computeIfAbsent(row.docId(), k -> new ArrayList<>()).add(row);
        }
        return out;
    }

}

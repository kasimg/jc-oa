package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.dto.ArReceiptView;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinReceivableReceiptMapper;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.ar.mapping.ArReceiptMapping;
import com.jc.oa.common.base.OaTexts;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户回款到账读服务 (reconcile ticket 05): 读端 GET /api/receipts 与后续项目月度对账台账
 * (ticket 08/09/10) 共用的回款来源读口 —— 按实际到账日/项目/客户/应收单查询与汇总原料。
 * 本期每张应收单一次全额确认一行, 表结构预留多笔到账; 转账批次总额不在此处计入。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ArReceiptQueryService {

    private final FinReceivableReceiptMapper receiptMapper;
    private final ArRefMapper refMapper;
    private final ArReceiptValidator validator;

    /** 读端点行集: 项目编号/客户/应收单号/日期或月份筛选 (非法范围 AR-0005); 到账日倒序 */
    public List<ArReceiptView> rows(String project, String customer, String receivable,
            String from, String to, String month) {
        ArReceiptValidator.DateRange range = validator.range(from, to, month);
        LambdaQueryWrapper<FinReceivableReceiptEntity> w = Wrappers.lambdaQuery();
        if (OaTexts.hasText(project)) {
            ArRefMapper.PrjRef ref = refMapper.byCode(OaTexts.trim(project));
            if (ref == null || ref.pid() == null) {
                return List.of();
            }
            w.eq(FinReceivableReceiptEntity::getProjectId, ref.pid());
        }
        if (OaTexts.hasText(customer)) {
            Long cid = ArMapping.custIdValue(customer);
            if (cid == null) {
                return List.of();
            }
            w.eq(FinReceivableReceiptEntity::getCustomerId, cid);
        }
        if (OaTexts.hasText(receivable)) {
            w.eq(FinReceivableReceiptEntity::getReceivableCode, OaTexts.trim(receivable));
        }
        applyRange(w, range.from(), range.to());
        w.orderByDesc(FinReceivableReceiptEntity::getReceivedOn).orderByDesc(FinReceivableReceiptEntity::getId);
        return views(receiptMapper.selectList(w));
    }

    /** 批量确认批次回款行 (返回体回读) */
    public List<ArReceiptView> byBatchId(Long batchId) {
        if (batchId == null) {
            return List.of();
        }
        return views(receiptMapper.selectList(Wrappers.<FinReceivableReceiptEntity>lambdaQuery()
                .eq(FinReceivableReceiptEntity::getBatchId, batchId)
                .orderByAsc(FinReceivableReceiptEntity::getId)));
    }

    /** 某应收单的到账记录 (下钻; 按 id 升序) */
    public List<ArReceiptView> byReceivableId(Long receivableId) {
        if (receivableId == null) {
            return List.of();
        }
        return views(receiptMapper.selectList(Wrappers.<FinReceivableReceiptEntity>lambdaQuery()
                .eq(FinReceivableReceiptEntity::getReceivableId, receivableId)
                .orderByAsc(FinReceivableReceiptEntity::getId)));
    }

    /**
     * 期间内全部有效回款记录 (供后续对账台账/看板/异常按实际到账月与项目归集;
     * 入参空 = 不限; 按到账日、id 升序)。
     */
    public List<FinReceivableReceiptEntity> receivedBetween(LocalDate from, LocalDate to) {
        LambdaQueryWrapper<FinReceivableReceiptEntity> w = Wrappers.lambdaQuery();
        applyRange(w, from, to);
        w.orderByAsc(FinReceivableReceiptEntity::getReceivedOn).orderByAsc(FinReceivableReceiptEntity::getId);
        return receiptMapper.selectList(w);
    }

    /** 实体行 → 视图 (批量装载客户简称与项目编号索引, 一次查禁 N+1) */
    public List<ArReceiptView> views(List<FinReceivableReceiptEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Refs refs = loadRefs();
        List<ArReceiptView> out = new ArrayList<>(rows.size());
        for (FinReceivableReceiptEntity r : rows) {
            out.add(ArReceiptMapping.view(r,
                    r.getCustomerId() == null ? "" : refs.customers.getOrDefault(r.getCustomerId(), ""),
                    r.getCustomerId() == null ? "" : refs.custShorts.getOrDefault(r.getCustomerId(), ""),
                    r.getProjectId() == null ? "" : refs.projs.getOrDefault(r.getProjectId(), "")));
        }
        return out;
    }

    /** 客户/简称/项目编号索引一次装载 */
    private Refs loadRefs() {
        return new Refs(customerIds(), customerShorts(), projectCodes());
    }

    private Map<Long, String> customerIds() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (Long cid : refMapper.customers()) {
            if (cid != null) {
                out.putIfAbsent(cid, String.valueOf(cid));
            }
        }
        return out;
    }

    private Map<Long, String> customerShorts() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (ArRefMapper.CustShortRef row : refMapper.customerShorts()) {
            if (row.id() != null && row.shortName() != null && !row.shortName().isBlank()) {
                out.putIfAbsent(row.id(), row.shortName());
            }
        }
        return out;
    }

    private Map<Long, String> projectCodes() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (ArRefMapper.PrjCodeRef row : refMapper.codeIndex()) {
            if (row.pid() != null && row.pcode() != null) {
                out.putIfAbsent(row.pid(), row.pcode());
            }
        }
        return out;
    }

    /** 反查索引 (字段直取, 不用 record 防出参钉误伤) */
    private static final class Refs {
        final Map<Long, String> customers;
        final Map<Long, String> custShorts;
        final Map<Long, String> projs;

        private Refs(Map<Long, String> customers, Map<Long, String> custShorts, Map<Long, String> projs) {
            this.customers = customers;
            this.custShorts = custShorts;
            this.projs = projs;
        }
    }

    private static void applyRange(LambdaQueryWrapper<FinReceivableReceiptEntity> w,
            LocalDate from, LocalDate to) {
        if (from != null) {
            w.ge(FinReceivableReceiptEntity::getReceivedOn, from);
        }
        if (to != null) {
            w.le(FinReceivableReceiptEntity::getReceivedOn, to);
        }
    }
}

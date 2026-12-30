package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.fin.FinConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.FinErrorCode;
import com.jc.oa.fin.dto.FinAccountRowView;
import com.jc.oa.fin.dto.FinBatchRowView;
import com.jc.oa.fin.dto.FinCostRowView;
import com.jc.oa.fin.dto.FinFlowRowView;
import com.jc.oa.fin.dto.FinRuleRowView;
import com.jc.oa.fin.entity.BankAccountEntity;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.entity.BankParseRuleEntity;
import com.jc.oa.fin.entity.BankPullBatchEntity;
import com.jc.oa.fin.entity.CostEntity;
import com.jc.oa.fin.mapper.BankAccountMapper;
import com.jc.oa.fin.mapper.BankFlowMapper;
import com.jc.oa.fin.mapper.BankParseRuleMapper;
import com.jc.oa.fin.mapper.BankPullBatchMapper;
import com.jc.oa.fin.mapper.CostMapper;
import com.jc.oa.fin.mapper.FinFieldDataRefMapper;
import com.jc.oa.fin.mapper.FinRefMapper;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.fin.mapping.FinMapping.BATCH_CARRIER;
import static com.jc.oa.fin.mapping.FinMapping.accountCode;
import static com.jc.oa.fin.mapping.FinMapping.batchState;
import static com.jc.oa.fin.mapping.FinMapping.dirText;
import static com.jc.oa.fin.mapping.FinMapping.flowCode;
import static com.jc.oa.fin.mapping.FinMapping.numOf;
import static com.jc.oa.fin.mapping.FinMapping.outNum;
import static com.jc.oa.fin.mapping.FinMapping.parseList;
import static com.jc.oa.fin.mapping.FinMapping.parseMap;
import static com.jc.oa.fin.mapping.FinMapping.ruleCode;
import static com.jc.oa.fin.mapping.FinMapping.sourceText;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.fin.mapping.FinMapping;

/**
 * fin 读服务 —— bootstrap tables.costs / bankAccounts / bankFlows 三键的唯一生产者
 * (契约 §1), E4 起再加 bankRules / bankBatches 两键 (写端点的回读也走本类的
 * {@code bankFlowRow/ruleRow/batchRow}, 保证写后返回行与读键逐键同形)。组装规则:
 * costs period ASC+code ASC、E 编码反查、source 中文; bankAccounts id ASC、rule/monthIn/monthOut 载体并装;
 * bankFlows trade_date DESC+id DESC、detailNode E 编码反查、state 由 excluded + live
 * 核销关系现算 (已剔除 优先,)、writeOffTo/proj/projName 由 live 关系现算 (projName = B7a Q-C 项目
 * 显示格); bankRules id ASC; bankBatches id DESC + rows 载体。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class FinQueryService {

    private final CostMapper costMapper;
    private final BankAccountMapper accountMapper;
    private final BankFlowMapper flowMapper;
    private final BankParseRuleMapper ruleMapper;
    private final BankPullBatchMapper batchMapper;
    private final FinRefMapper refMapper;
    private final FinFieldDataRefMapper fieldDataMapper;

    // ---------- 键 1: costs ----------

    /** bootstrap 用: 成本台账全量快照 (注解 View 直出, FA2 面 4), period ASC + code ASC (契约 §1 排序) */
    public List<FinCostRowView> costs() {
        Map<Long, String> codes = nodeCodes();
        return costMapper.selectList(Wrappers.<CostEntity>lambdaQuery()
                        .orderByAsc(CostEntity::getPeriod).orderByAsc(CostEntity::getId))
                .stream()
                .map(r -> new FinCostRowView(text(r.getPeriod()),
                        r.getNodeId() == null ? EMPTY : codes.getOrDefault(r.getNodeId(), EMPTY),
                        outNum(r.getAmount()), sourceText(r.getSource())))
                .sorted(Comparator.comparing(FinCostRowView::month).thenComparing(FinCostRowView::code))
                .collect(Collectors.toList());
    }

    // ---------- 键 2: bankAccounts ----------

    /** bootstrap 用: 对公账户全量 (注解 View 直出, FA2 面 3), id ASC; rule/monthIn/monthOut 载体并装 (契约 §1) */
    public List<FinAccountRowView> bankAccounts() {
        Map<Long, Map<String, Object>> carriers = carriers(fieldDataMapper.accountCarriers());
        return accountMapper.selectList(Wrappers.<BankAccountEntity>lambdaQuery().orderByAsc(BankAccountEntity::getId))
                .stream().map(a -> {
                    Map<String, Object> c = carriers.getOrDefault(a.getId(), new LinkedHashMap<>());
                    return new FinAccountRowView(accountCode(a.getId()), text(a.getShortName()),
                            text(a.getPayer()), text(a.getBank()), text((String) c.get(FinConstants.KEY_RULE)),
                            numOf(c.get(FinConstants.KEY_MONTH_IN)), numOf(c.get(FinConstants.KEY_MONTH_OUT)),
                            outNum(a.getBalance()));
                }).collect(Collectors.toList());
    }

    // ---------- 键 3: bankFlows ----------

    /** bootstrap/端点共用: 流水全量 (注解 View 直出, FA2 面 3), trade_date DESC + id DESC; 核销态现算 (契约 §1) */
    public List<FinFlowRowView> bankFlows() {
        Map<Long, String> codes = nodeCodes();
        Map<Long, Map<String, Object>> carriers = carriers(fieldDataMapper.flowCarriers());
        Map<Long, String> accountNames = accountNames();
        Map<Long, FinRefMapper.LiveMatch> matches = liveMatches();
        Map<Long, String> prjCodes = prjCodes();
        Map<Long, String> prjNames = prjNames();
        return flowMapper.selectList(Wrappers.<BankFlowEntity>lambdaQuery()
                        .orderByDesc(BankFlowEntity::getTradeDate).orderByDesc(BankFlowEntity::getId))
                .stream().map(f -> flowRowOf(f, codes, carriers, accountNames, matches, prjCodes, prjNames))
                .collect(Collectors.toList());
    }

    /** 写端点回读单行流水 (E4 核销: 前端拿它原地覆盖那一行, 形状与 bankFlows 行逐键一致)。
     * 行不在 (FIN-0006) 原空 Map 分支不可达 —— 三调用方 (addFlow/excludeFlow/writeOff) 均先拦,
     */
    public FinFlowRowView bankFlowRow(long id) {
        BankFlowEntity f = FinErrorCode.FLOW_NOT_FOUND.require(flowMapper.selectById(id));
        return flowRowOf(f, nodeCodes(), carriers(fieldDataMapper.flowCarriers()),
                accountNames(), liveMatches(), prjCodes(), prjNames());
    }

    /** 核销关系 flow_id → 行 (一笔流水最多一条 live 关系, uk 兜底) */
    private Map<Long, FinRefMapper.LiveMatch> liveMatches() {
        return refMapper.liveMatches().stream()
                .collect(Collectors.toMap(FinRefMapper.LiveMatch::flowId, m -> m, (a, b) -> a));
    }

    /** 账户 id → 简称 (流水行 account 反查) */
    private Map<Long, String> accountNames() {
        return accountMapper.selectList(null).stream()
                .collect(Collectors.toMap(BankAccountEntity::getId, a -> text(a.getShortName())));
    }

    /** 单行流水组装 (契约 §1 逐键): corrected 仅 true 出键 (null 由 NON_NULL 吃掉); live match → 已核销;
     * projName = B7a Q-C 项目显示格 (alloc 首项 projectId 反查项目名, 悬空/空挂回空串) */
    private FinFlowRowView flowRowOf(BankFlowEntity f, Map<Long, String> codes,
            Map<Long, Map<String, Object>> carriers, Map<Long, String> accountNames,
            Map<Long, FinRefMapper.LiveMatch> matches, Map<Long, String> prjCodes,
            Map<Long, String> prjNames) {
        Map<String, Object> c = carriers.getOrDefault(f.getId(), new LinkedHashMap<>());
        FinRefMapper.LiveMatch match = matches.get(f.getId());
        // : excluded 非 0 = 解析流程清洗掉的行 (退款/互转/贷款本金), 优先于核销态 —— 剔除与核销互斥
        boolean excluded = f.getExcluded() != null && f.getExcluded() != 0;
        Object pid = projIdOf(match);
        return new FinFlowRowView(flowCode(f.getId()),
                f.getTradeDate() == null ? EMPTY : f.getTradeDate().toString(),
                dirText(f.getDirection()), text(f.getSummary()),
                Boolean.TRUE.equals(f.getCorrected()) ? Boolean.TRUE : null,
                f.getNodeId() == null ? EMPTY : codes.getOrDefault(f.getNodeId(), EMPTY),
                text((String) c.get(FinConstants.KEY_SOURCE)),
                excluded ? FinConstants.BATCH_EXCLUDED : (match == null ? FinConstants.WRITE_OFF_TODO : FinConstants.WRITE_OFF_DONE),
                outNum(f.getAmount()),
                text(f.getCounterparty()),
                f.getBankAccountId() == null ? EMPTY : accountNames.getOrDefault(f.getBankAccountId(), EMPTY),
                match == null || pid == null ? EMPTY : prjCodes.getOrDefault(pid, EMPTY),
                pid == null ? EMPTY : prjNames.getOrDefault(pid, EMPTY),
                match == null ? EMPTY : text(match.docCode()),
                noDocNote(match));
    }

    /** 核销 alloc 首项 projectId (空挂/形状不合法 → null, proj/projName 双双回空串) */
    private Long projIdOf(FinRefMapper.LiveMatch match) {
        if (match == null) {
            return null;
        }
        List<Object> alloc = parseList(match.alloc());
        if (alloc.isEmpty() || !(alloc.get(0) instanceof Map<?, ?>)) {
            return null;
        }
        Object pid = ((Map<?, ?>) alloc.get(0)).get(FinConstants.PROJECT_ID);
        return pid instanceof Number number ? number.longValue() : null;
    }

    /** 无单据核销的表态备注 (/): 随核销关系行落 note 列 (起前端表态随 basis 写入),
     */
    private String noDocNote(FinRefMapper.LiveMatch match) {
        if (match == null) {
            return EMPTY;
        }
        return match.kind() != null && match.kind() == 3 ? text(match.note()) : EMPTY;
    }

    // ---------- 键 4/5: bankRules + bankBatches (E4 起本域有写端点, 两键随写换水) ----------

    /** bootstrap 用: 解析规则全量, id ASC → 前端 ParseRule 六键 (原站 bankRules 同为账户级一行) */
    public List<Map<String, Object>> bankRules() {
        return ruleMapper.selectList(Wrappers.<BankParseRuleEntity>lambdaQuery().orderByAsc(BankParseRuleEntity::getId))
                .stream().map(this::ruleRow).map(FinMapping::toMap).collect(Collectors.toList());
    }

    /** 规则行组装 (写端点回读共用): skip_rows 空归 0, enabled 归布尔 */
    public FinRuleRowView ruleRow(BankParseRuleEntity r) {
        return new FinRuleRowView(ruleCode(r.getId()), text(r.getName()), text(r.getFmt()),
                text(r.getAcctShort()), r.getSkipRows() == null ? 0 : r.getSkipRows(),
                Boolean.TRUE.equals(r.getEnabled()));
    }

    /** bootstrap 用: 导入批次全量, id DESC (新批次在前, 照 mock unshift 排法) */
    public List<Map<String, Object>> bankBatches() {
        Map<Long, Map<String, Object>> carriers = carriers(fieldDataMapper.batchCarriers());
        return batchMapper.selectList(Wrappers.<BankPullBatchEntity>lambdaQuery().orderByDesc(BankPullBatchEntity::getId))
                .stream().map(b -> batchRowOf(b, carriers.getOrDefault(b.getId(), new LinkedHashMap<>())))
                .map(FinMapping::toMap).collect(Collectors.toList());
    }

    /** 写端点回读单行批次 (rows 载体按主键单读) */
    public FinBatchRowView batchRow(BankPullBatchEntity b) {
        return batchRowOf(b, parseMap(fieldDataMapper.dataOf(BATCH_CARRIER, b.getId())));
    }

    /** 批次行组装: id 直接给业务批次号 code (页签「批次号」列), at = 导入日 YYYY-MM-DD */
    private FinBatchRowView batchRowOf(BankPullBatchEntity b, Map<String, Object> carrier) {
        return new FinBatchRowView(text(b.getCode()), text(b.getAcctShort()), text(b.getFileName()),
                numOf(carrier.get(FinConstants.KEY_ROWS)), batchState(b.getState()),
                b.getCreatedAt() == null ? EMPTY : b.getCreatedAt().toLocalDate().toString());
    }

    // ---------- 内部件 ----------

    /** exp_node id→code 索引 (包可见: FinCashExpenseQuery 拆分件共用, 300 行上限倒逼拆类) */
    Map<Long, String> nodeCodes() {
        return refMapper.nodeCodes().stream().collect(Collectors.toMap(
                FinRefMapper.NodeRef::nid, m -> text(m.code()), (a, b) -> a));
    }

    /** prj_project id→code 索引 */
    private Map<Long, String> prjCodes() {
        return refMapper.prjCodes().stream().collect(Collectors.toMap(
                FinRefMapper.PrjCodeRef::pid, m -> text(m.code()), (a, b) -> a));
    }

    /** prj_project id→name 索引 (B7a Q-C: bankFlows 行内 projName 服务端解析, 悬空由装配侧兜空串) */
    private Map<Long, String> prjNames() {
        return refMapper.prjNames().stream().collect(Collectors.toMap(
                FinRefMapper.PrjNameRef::pid, m -> text(m.pname()), (a, b) -> a));
    }

    /** sys_field_data 载体装载: biz_id → data Map (坏行宽容跳过) */
    private Map<Long, Map<String, Object>> carriers(List<FinFieldDataRefMapper.CarrierRef> rows) {
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        for (FinFieldDataRefMapper.CarrierRef r : rows) {
            if (r.bid() != null) {
                Map<String, Object> data = parseMap(r.data());
                if (!data.isEmpty()) {
                    out.put(r.bid(), data);
                }
            }
        }
        return out;
    }
}

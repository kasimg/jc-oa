package com.jc.oa.fin.service;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.FinErrorCode;
import com.jc.oa.fin.dto.FinBatchRowView;
import com.jc.oa.fin.dto.FinFlowRowView;
import com.jc.oa.fin.dto.FinRuleRowView;
import com.jc.oa.fin.dto.BatchAddRequest;
import com.jc.oa.fin.dto.BatchSettleRequest;
import com.jc.oa.fin.dto.FlowAddRequest;
import com.jc.oa.fin.dto.RuleSaveRequest;
import com.jc.oa.fin.entity.BankAccountEntity;
import com.jc.oa.fin.entity.BankFlowMatchEntity;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.entity.BankParseRuleEntity;
import com.jc.oa.fin.entity.BankPullBatchEntity;
import com.jc.oa.fin.mapper.BankAccountMapper;
import com.jc.oa.fin.mapper.BankFlowMapper;
import com.jc.oa.fin.mapper.BankFlowMatchMapper;
import com.jc.oa.fin.mapper.BankParseRuleMapper;
import com.jc.oa.fin.mapper.BankPullBatchMapper;
import com.jc.oa.system.sysadmin.service.SysFieldCarrierWriteService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.fin.mapping.FinMapping.BATCH_CARRIER;
import static com.jc.oa.fin.mapping.FinMapping.idOfCode;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.fin.factory.BankFactory;

/**
 * 银行流水配置写服务 (E4, 契约 fin.md §2) —— /bank 页解析规则增改启停、导入批次生成与确认落库;
 * 核销在 {@link BankMatchWriteService}, 同一 controller 出口。校验语义逐条照前端 {@code banks.ts}。
 *
 * <p>三要点: ① 服务端为权威 —— 规则/批次挂真实账户 (V19 bank/payer NOT NULL 由 bank_account 带出),
 * 批次号服务端生成, 操作人取会话; ② 不造流水行 —— 前端从不解析对账单、行级事实表需逐行日期/方向/金额
 * 造不出来, 故「确认落表」只翻状态+posted_at; ③ 写后回读 {@link FinQueryService} 行组装对齐 bootstrap 读键。</p>
 *
 * <p> 起再加流水两动作 {@code addFlow} (手工录入真插行、分类留未归类池) 与 {@code excludeFlow}
 * (退款剔除 excluded=2、一次性、读侧 state 现算「已剔除」)。</p>
 */
@Service
@RequiredArgsConstructor
public class BankWriteService {

    private final BankParseRuleMapper ruleMapper;
    private final BankPullBatchMapper batchMapper;
    private final BankAccountMapper accountMapper;
    private final BankFlowMapper flowMapper;
    private final BankFlowMatchMapper flowMatchMapper;
    private final SysFieldCarrierWriteService carrierWriteService;
    private final FinQueryService queryService;
    private final BankFactory factory;

    // ---------- 解析规则 ----------

    /** 新增/编辑合一: id 空 = 插入, 有值 = 整表单覆盖 (六键全回传, 无稀疏 patch) */
    @Transactional
    public FinRuleRowView saveRule(RuleSaveRequest req) {
        BankParseRuleEntity current = loadRule(req.id());
        BankAccountEntity account = requireAccount(req.account());
        BankParseRuleEntity next = factory.parseRule(account, req);
        if (current == null) {
            ruleMapper.insert(next);
        } else {
            next.setId(current.getId());
            ruleMapper.updateById(next);
        }
        return queryService.ruleRow(next);
    }

    /** 启用/停用就地翻转 (只 set enabled 一列, 其余列不动) */
    @Transactional
    public FinRuleRowView toggleRule(String id) {
        BankParseRuleEntity current = loadRule(id);
        BankParseRuleEntity patch = factory.ruleTogglePatch(current);
        ruleMapper.updateById(patch);
        BankParseRuleEntity saved = ruleMapper.selectById(current.getId());
        return queryService.ruleRow(saved == null ? patch : saved);
    }

    /** id 空 = 新增 (返回 null); 有值则必须指向未删行 —— 与合同域 E3 同口径: 前端拿着别处删掉的
     */
    private BankParseRuleEntity loadRule(String id) {
        String code = blankToNull(id);
        if (code == null) {
            return null;
        }
        Long pk = idOfCode(code);
        return FinErrorCode.RULE_NOT_FOUND.require(pk == null ? null : ruleMapper.selectById(pk));
    }

    // ---------- 导入批次 ----------

    /**
     * 生成待确认批次 (state=0)。规则与主体按 account 反解快照: 一个账户挂多条启用规则时取最近
     * 维护的那条 (id DESC, 用户后加的规则意图生效), 无启用规则拒 FIN-0005 (rule_id NOT NULL)。
     * 行数落 sys_field_data 载体 —— 批次表没有行数列 (见类注释「不造流水行」)。
     */
    @Transactional
    public FinBatchRowView addBatch(BatchAddRequest req) {
        BankAccountEntity account = requireAccount(req.account());
        BankParseRuleEntity rule = enabledRuleOf(account.getShortName());
        BankPullBatchEntity row = factory.pullBatch(account, rule, req);
        batchMapper.insert(row);
        writeCarrier(row.getId(), req.rows() == null ? 0 : Math.max(0, req.rows()));
        return queryService.batchRow(row);
    }

    /** 待确认批次 → 已落表(1) / 已剔除(2); 非待确认再确认拒 FIN-0004 (V19「落表不可撤销」) */
    @Transactional
    public FinBatchRowView settleBatch(BatchSettleRequest req) {
        BankPullBatchEntity current = FinErrorCode.BATCH_NOT_FOUND.require(
                batchMapper.selectOne(Wrappers.<BankPullBatchEntity>lambdaQuery()
                        .eq(BankPullBatchEntity::getCode, trim(req.id()))));
        if (!Integer.valueOf(FinConstants.BATCH_STATE_PENDING).equals(current.getState())) {
            throw FinErrorCode.BATCH_HANDLED.of();
        }
        boolean posted = FinConstants.BATCH_POSTED.equals(trim(req.state()));
        BankPullBatchEntity patch = factory.batchStatePatch(current, posted);
        batchMapper.updateById(patch);
        BankPullBatchEntity saved = batchMapper.selectById(current.getId());
        return queryService.batchRow(saved == null ? patch : saved);
    }

    // ---------- 流水录入 / 退款剔除 ----------

    /**
     * 手工录入单笔流水: 真插 bank_flow 行, 分类/批次留默认 (未归类池, v14)。必填/方向/金额/账户反解全在
     * service 拦, 不挂 Bean Validation —— 否则全局处理器拼字段名前缀进 message, 抢掉给用户的原句。
     */
    @Transactional
    public FinFlowRowView addFlow(FlowAddRequest req) {
        String dir = trim(req.dir());
        if (!hasText(req.date()) || !hasText(req.payer())
                || !hasText(req.summary()) || !hasText(req.account())) {
            throw FinErrorCode.FLOW_FIELD_REQUIRED.of();
        }
        if (!FinConstants.DIR_IN.equals(dir) && !FinConstants.DIR_OUT.equals(dir)) {
            throw FinErrorCode.DIRECTION_BAD.of();
        }
        LocalDate date = parseDate(req.date());
        BigDecimal amount = req.amount() == null ? BigDecimal.ZERO : req.amount();
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw FinErrorCode.AMOUNT_POSITIVE.of();
        }
        BankAccountEntity account = requireAccount(req.account());
        BankFlowEntity row = factory.bankFlow(account, date, FinConstants.DIR_IN.equals(dir), amount,
                trim(req.summary()), trim(req.payer()));
        flowMapper.insert(row);
        return queryService.bankFlowRow(row.getId());
    }

    /**
     * 确认为退款并剔除 (解析流程候选腿): excluded 置 2。一次性 —— 非支出/已剔除/已核销 (有活关系) 一律 FIN-0009, 文案同前端。
     */
    @Transactional
    public FinFlowRowView excludeFlow(String flowId) {
        Long pk = idOfCode(flowId);
        BankFlowEntity flow = FinErrorCode.FLOW_NOT_FOUND.require(pk == null ? null : flowMapper.selectById(pk));
        boolean pendingExpense = Integer.valueOf(FinConstants.FLOW_DIRECTION_OUT).equals(flow.getDirection())
                && (flow.getExcluded() == null || flow.getExcluded() == 0)
                && flowMatchMapper.selectCount(Wrappers.<BankFlowMatchEntity>lambdaQuery()
                        .eq(BankFlowMatchEntity::getFlowId, flow.getId())
                        .eq(BankFlowMatchEntity::getVoided, false)) == 0;
        if (!pendingExpense) {
            throw FinErrorCode.FLOW_NOT_PENDING.of();
        }
        BankFlowEntity patch = factory.flowExcludePatch(flow);
        flowMapper.updateById(patch);
        return queryService.bankFlowRow(flow.getId());
    }

    // ---------- 内部件 ----------

    /** 交易日期 YYYY-MM-DD 解析 (前端日期控件恒出该形状; 脏值折框架句 COMMON-0001 而非 500) */
    private LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(text(raw));
        } catch (DateTimeParseException e) {
            throw FinErrorCode.TRADE_DATE_FMT.of();
        }
    }

    /** 账户简称 → bank_account 行 (规则/批次都挂在真实账户上, 对不上拒 FIN-0002) */
    private BankAccountEntity requireAccount(String shortName) {
        return FinErrorCode.ACCOUNT_NOT_FOUND.require(accountMapper.selectOne(
                Wrappers.<BankAccountEntity>lambdaQuery()
                        .eq(BankAccountEntity::getShortName, trim(shortName))
                        .orderByAsc(BankAccountEntity::getId).last(OaConstants.SQL_LIMIT_ONE)));
    }

    private BankParseRuleEntity enabledRuleOf(String acctShort) {
        return FinErrorCode.RULE_MISSING.require(ruleMapper.selectOne(Wrappers.<BankParseRuleEntity>lambdaQuery()
                .eq(BankParseRuleEntity::getAcctShort, acctShort)
                .eq(BankParseRuleEntity::getEnabled, true)
                .orderByDesc(BankParseRuleEntity::getId).last(OaConstants.SQL_LIMIT_ONE)));
    }

    /** 载体 upsert (uk_sys_field_data 一行一对象; 走 system 载体写窄门面 SysFieldCarrierWriteService, 簇D 拍板) */
    private void writeCarrier(long batchId, int rows) {
        carrierWriteService.upsert(BATCH_CARRIER, batchId,
                String.format(FinConstants.FMT_CARRIER_ROWS, rows));
    }
}

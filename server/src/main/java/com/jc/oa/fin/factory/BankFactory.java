package com.jc.oa.fin.factory;

import com.jc.oa.fin.FinConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.fin.FinErrorCode;
import com.jc.oa.fin.dto.BatchAddRequest;
import com.jc.oa.fin.dto.RuleSaveRequest;
import com.jc.oa.fin.dto.WriteOffRequest;
import com.jc.oa.fin.entity.BankAccountEntity;
import com.jc.oa.fin.entity.BankFlowMatchEntity;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.entity.BankParseRuleEntity;
import com.jc.oa.fin.entity.BankPullBatchEntity;
import com.jc.oa.fin.mapper.BankPullBatchMapper;
import com.jc.oa.fin.mapper.FinRefMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.fin.mapping.FinMapping;

/**
 * 银行流水域实体初始化出口): 解析规则/导入批次/流水行/核销关系与其 patch 载体的「造行」单点。
 * 发号 (IB-YYMM-NNN) 与默认列收这里, 业务 service 只管校验、编排与 insert/update;
 * alloc/mode 等造行内容计算只服务行构造, 一并收拢。
 */
@Component
@RequiredArgsConstructor
public class BankFactory {

    /** 规则表单没有「日期列」输入, V19 date_col NOT NULL → 落占位列名 (补输入属 S 线) */
    private static final String DEFAULT_DATE_COL = FinConstants.DEFAULT_DATE_COL;

    /** 同上: V19 payee_col NOT NULL */
    private static final String DEFAULT_PAYEE_COL = FinConstants.DEFAULT_PAYEE_COL;

    /** 同上: V19 match_cols JSONB NOT NULL (备注匹配列数组, 空数组 = 不拼备注列) */
    private static final String DEFAULT_MATCH_COLS = FinConstants.JSON_EMPTY;

    /** 批次号月段 IB-YYMM-NNN */

    private final BankPullBatchMapper batchMapper;
    private final FinRefMapper refMapper;
    private final SecuritySessionService sessionService;

    /** 解析规则行 (新增插入与编辑整表覆盖共用): 六键快照 + 占位列 + 启停 */
    public BankParseRuleEntity parseRule(BankAccountEntity account, RuleSaveRequest req) {
        BankParseRuleEntity next = new BankParseRuleEntity();
        next.setName(trim(req.name()));
        next.setBank(account.getBank());
        next.setPayer(account.getPayer());
        next.setAcctShort(account.getShortName());
        next.setFmt(trim(req.format()));
        next.setSkipRows(req.headerRows() == null ? 0 : Math.max(0, req.headerRows()));
        next.setDateCol(DEFAULT_DATE_COL);
        next.setPayeeCol(DEFAULT_PAYEE_COL);
        next.setMatchCols(DEFAULT_MATCH_COLS);
        next.setEnabled(req.enabled() == null || req.enabled());
        return next;
    }

    /** 规则启停就地翻转 patch (只 set enabled 一列, 其余列不动) */
    public BankParseRuleEntity ruleTogglePatch(BankParseRuleEntity current) {
        BankParseRuleEntity patch = new BankParseRuleEntity();
        patch.setId(current.getId());
        patch.setEnabled(!Boolean.TRUE.equals(current.getEnabled()));
        return patch;
    }

    /** 待确认批次新行 (state=0): 账户/规则快照 + 服务端发号 IB-YYMM-NNN */
    public BankPullBatchEntity pullBatch(BankAccountEntity account, BankParseRuleEntity rule, BatchAddRequest req) {
        BankPullBatchEntity row = new BankPullBatchEntity();
        row.setCode(nextBatchCode());
        row.setRuleId(rule.getId());
        row.setRuleName(text(rule.getName()));
        row.setAcctShort(account.getShortName());
        row.setPayer(account.getPayer());
        row.setFileName(trim(req.file()));
        row.setState(FinConstants.BATCH_STATE_PENDING);
        row.setOperatorName(operator());
        return row;
    }

    /** 批次落表/剔除 patch: state BATCH_STATE_POSTED/EXCLUDED, 落表补 posted_at */
    public BankPullBatchEntity batchStatePatch(BankPullBatchEntity current, boolean posted) {
        BankPullBatchEntity patch = new BankPullBatchEntity();
        patch.setId(current.getId());
        patch.setState(posted ? FinConstants.BATCH_STATE_POSTED : FinConstants.BATCH_STATE_EXCLUDED);
        if (posted) {
            patch.setPostedAt(OaTime.now());
        }
        return patch;
    }

    /** 手工录入流水行: 分类/批次留默认 (未归类池), direction 收入=FLOW_DIRECTION_IN 支出=FLOW_DIRECTION_OUT */
    public BankFlowEntity bankFlow(BankAccountEntity account, LocalDate date, boolean income,
            BigDecimal amount, String summary, String counterparty) {
        BankFlowEntity row = new BankFlowEntity();
        row.setBankAccountId(account.getId());
        row.setTradeDate(date);
        row.setDirection(income ? FinConstants.FLOW_DIRECTION_IN : FinConstants.FLOW_DIRECTION_OUT);
        row.setAmount(amount);
        row.setSummary(summary);
        row.setCounterparty(counterparty);
        return row;
    }

    /** 退款剔除 patch: excluded 置 2 (一次性) */
    public BankFlowEntity flowExcludePatch(BankFlowEntity flow) {
        BankFlowEntity patch = new BankFlowEntity();
        patch.setId(flow.getId());
        patch.setExcluded(2);
        return patch;
    }

    /** 核销关系行: kind 决定 V19 数值, mode/alloc 两链照前端候选口径现算 */
    public BankFlowMatchEntity match(BankFlowEntity flow, WriteOffRequest req) {
        String kind = trim(req.kind());
        boolean noDoc = FinConstants.KIND_NO_DOC.equals(kind);
        BankFlowMatchEntity row = new BankFlowMatchEntity();
        row.setFlowId(flow.getId());
        row.setKind(noDoc ? 3 : FinConstants.KIND_SETTLE_PAY.equals(kind) ? 1 : 2);
        row.setDocCode(blankToNull(req.docId()));
        row.setMode(modeOf(req, noDoc));
        row.setAlloc(noDoc ? noDocAlloc(req, flow) : alloc(req));
        row.setNote(trim(req.basis()));
        row.setOperatorName(operator());
        return row;
    }

    /** 同月批次计数 +1 → IB-YYMM-NNN (撞号由 uk_bank_pull_batch_code 在库侧兜) */
    private String nextBatchCode() {
        String prefix = FinConstants.BATCH_CODE_PREFIX + OaTime.today().format(OaTime.YYMM) + FinConstants.SEP_DASH;
        return prefix + String.format(FinConstants.FMT_BATCH_SEQ, batchMapper.countByCodePrefix(prefix) + 1);
    }

    /** V19 mode 值域: 无单据挂上项目 = 财务补挂, 空挂 = 兜底·非项目支出; 三链照前端候选 */
    private String modeOf(WriteOffRequest req, boolean noDoc) {
        String kind = trim(req.kind());
        if (!noDoc) {
            if (FinConstants.KIND_SETTLE_PAY.equals(kind)) {
                return FinConstants.MODE_SETTLE_CHAIN;
            }
            return FinConstants.KIND_EXPENSE_PAY.equals(kind)
                    ? FinConstants.MODE_EXPENSE_CHAIN : FinConstants.MODE_REIM_CHAIN;
        }
        return hasText(req.proj()) ? FinConstants.MODE_FIN_ATTACH : FinConstants.MODE_FALLBACK;
    }

    /**
     * 无单据的 alloc: 手工指定项目 → 单行 {projectId, projectName, amount=流水金额}
     * (没有单据金额可对, 不消费 req.amount); 未指定 / 项目查不到 → 空数组 = 非项目支出。
     */
    private String noDocAlloc(WriteOffRequest req, BankFlowEntity flow) {
        return allocOf(trim(req.proj()), flow.getAmount());
    }

    /**
     * alloc = [{projectId, projectName, amount}]: 前端候选带的是项目 code (PRJ-xxx), 反查数字主键。
     * 项目查不到 (跨域过渡档/手工脏值) 则出空数组 —— 流水照旧核销成功, 只是项目归属留空。
     */
    private String alloc(WriteOffRequest req) {
        return allocOf(trim(req.proj()), amount(req.amount()));
    }

    private String allocOf(String code, BigDecimal amount) {
        FinRefMapper.PrjRef project = code == null ? null : refMapper.prjByCode(code);
        if (project == null) {
            return FinConstants.JSON_EMPTY;
        }
        Map<String, Object> line = new LinkedHashMap<>();
        line.put(FinConstants.PROJECT_ID, project.pid());
        line.put(FinConstants.PROJECT_NAME, project.name());
        line.put(FinConstants.AMOUNT, amount);
        return FinMapping.writeJson(List.of(line));
    }

    private BigDecimal amount(String raw) {
        String value = trim(raw);
        if (value == null) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw FinErrorCode.AMOUNT_NOT_NUM.of();
        }
    }

    /** 操作人显示名 (会话 nickname, 无会话兜底「系统」保 NOT NULL; ar 域同款口径) */
    private String operator() {
        LoginPrincipal principal = sessionService.current();
        return principal == null ? OaConstants.SYSTEM_NAME : text(principal.nickname());
    }
}

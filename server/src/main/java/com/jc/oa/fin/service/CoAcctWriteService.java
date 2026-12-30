package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.fin.FinConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.fin.CoAcctErrorCode;
import com.jc.oa.fin.dto.FinCoAcctView;
import com.jc.oa.fin.dto.CoAcctRemoveRequest;
import com.jc.oa.fin.dto.CoAcctSaveRequest;
import com.jc.oa.fin.entity.CoAccountEntity;
import com.jc.oa.fin.mapper.CoAccountLogMapper;
import com.jc.oa.fin.mapper.CoAccountMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.fin.mapping.FinMapping.kindText;
import static com.jc.oa.fin.mapping.FinMapping.kindOf;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.fin.mapping.FinMapping.writeJson;
import com.jc.oa.fin.factory.CoAcctFactory;
import com.jc.oa.common.base.OaTexts;

/**
 * 公司账户写服务 —— /coacct 页两处写链:
 * 账户新增/编辑 (/api/coacct/save, id 空 = 新增) 与删除 (/api/coacct/remove)。
 *
 * <p>校验五句照前端 {@code coaccts.ts} 逐字同句 (主体/银行/账号必填 + 归一化查重 + 账户不存在),
 * 必填与查重一律在 service 判 (DTO 不挂 Bean Validation 免 COMMON-0001 抢文案, 本域先例)。
 * 账号唯一在应用层按 <b>live 行归一化</b>比 (去空格横线, {@link CoAcctQueryService#normalize});
 * 库侧 uk_co_account_no 自 V224 起是 live 行部分唯一索引 (WHERE deleted = FALSE, 软删行不占号,
 * 删后重录同号放行 —— 2026-11-07 拍板); 应用层查重与落库之间的并发窗口撞唯一时
 * catch 折 COA-0004 同句人话, 不许裸 500。</p>
 *
 * <p>留痕: V18 co_account_log append-only, 保存时每变一个字段落一行 (字段序照前端 CO_ACCT_FIELDS:
 * 公司主体/开户银行/银行账号/账户类型), 无差异不落行 (空留痕会被后人当成真口径变更去追,
 * ExpConfigWriteService 同款纪律); 新建落「新建」首条, to=「主体 · 银行 · 账号」与前端同句。
 * 删除拦截照前端 coAcctDeleteBlock 口径适配长句 (主体 · 银行 判, 括号里交代为什么)。</p>
 */
@Service
@RequiredArgsConstructor
public class CoAcctWriteService {

    private final CoAccountMapper accountMapper;
    private final CoAccountLogMapper logMapper;
    private final CoAcctQueryService query;
    private final SecuritySessionService sessionService;
    private final CoAcctFactory factory;

    /** 归一化后的保存输入: trim 过的三必填 + 值域内 kind + 编号定位到的既有行 (null = 新增);
     */
    public record CoAcctSaveInput(String payer, String bank, String acctNo, Integer kind, CoAccountEntity exist) {
    }

    /** 新增/编辑合一: 必填三条 + 值域 + 查重全过才落库; 返回「写后整键」coAccounts (先例) */
    @Transactional
    public List<FinCoAcctView> save(CoAcctSaveRequest req) {
        CoAcctSaveInput in = requireValid(req);
        String who = operator();
        if (in.exist() == null) {
            insertNew(in, who);
        } else {
            updateExist(in, who);
        }
        return query.coAcctViews();
    }

    /** 校验段: 必填三条 + 账户类型值域 + 编号存在 + 归一化查重, 全过才放行 (四句与前端逐字同) */
    private CoAcctSaveInput requireValid(CoAcctSaveRequest req) {
        String payer = blankToNull(req.payer());
        String bank = blankToNull(req.bank());
        String acctNo = blankToNull(req.acctNo());
        if (payer == null) {
            throw CoAcctErrorCode.PAYER_EMPTY.of();
        }
        if (bank == null) {
            throw CoAcctErrorCode.BANK_EMPTY.of();
        }
        if (acctNo == null) {
            throw CoAcctErrorCode.ACCT_NO_EMPTY.of();
        }
        Integer kind = kindOf(OaTexts.trim(req.kind()));
        if (kind == null) {
            throw CoAcctErrorCode.KIND_BAD.of();
        }
        Long pk = CoAcctQueryService.coAcctId(req.id());
        CoAccountEntity exist = query.liveRow(pk);
        if (pk != null && exist == null) {
            throw CoAcctErrorCode.NOT_FOUND.of();
        }
        if (dupTaken(acctNo, exist)) {
            throw CoAcctErrorCode.ACCT_NO_DUP.of();
        }
        return new CoAcctSaveInput(payer, bank, acctNo, kind, exist);
    }

    /** 新增: 插 live 行 + 「新建」首条留痕; 并发窗撞库侧 live 唯一折 COA-0004 同句人话 */
    private void insertNew(CoAcctSaveInput in, String who) {
        CoAccountEntity row = factory.coAccount(in);
        try {
            accountMapper.insert(row);
        } catch (DuplicateKeyException e) {
            // 并发窗口: 应用层 live 查重已放行, 落库时同号先行插入, 这里折同句人话
            throw CoAcctErrorCode.ACCT_NO_DUP.of();
        }
        insertLog(row.getId(), Map.of(FinConstants.FIELD, FinConstants.LOG_CREATE, FinConstants.FROM, EMPTY,
                FinConstants.TO, in.payer() + FinConstants.SEP_DOT + in.bank() + FinConstants.SEP_DOT + in.acctNo()), who);
    }

    /** 编辑: 全字段覆写 + 逐字段差异留痕 (无差异不落行, 空留痕会被后人当成真口径变更去追) */
    private void updateExist(CoAcctSaveInput in, String who) {
        List<Map<String, String>> diffs = diff(in.exist(), in.payer(), in.bank(), in.acctNo(),
                kindText(in.kind()));
        accountMapper.updateById(factory.coAccountPatch(in));
        for (Map<String, String> d : diffs) {
            insertLog(in.exist().getId(), d, who);
        }
    }

    /** 删除: 引用拦截 (主体 · 银行 降级判) → 软删主行; 留痕历史行保留 (append-only 审计语义) */
    @Transactional
    public List<FinCoAcctView> remove(CoAcctRemoveRequest req) {
        Long pk = CoAcctQueryService.coAcctId(req.id());
        CoAccountEntity row = CoAcctErrorCode.NOT_FOUND.require(query.liveRow(pk));
        String payer = text(row.getPayer());
        String bank = text(row.getBank());
        if (query.flowRefs().contains(payer + FinConstants.SEP_BAR + bank)) {
            throw CoAcctErrorCode.FLOW_USED.of(payer, bank, payer, bank);
        }
        accountMapper.deleteById(row.getId());
        return query.coAcctViews();
    }

    /** 归一化查重: live 行集合、编辑豁免自身旧号 (前端 acctNoTaken(selfId) 同判据) */
    private boolean dupTaken(String acctNo, CoAccountEntity self) {
        Set<String> nos = query.normalizedNos();
        if (self != null) {
            nos.remove(CoAcctQueryService.normalize(self.getAcctNo()));
        }
        return nos.contains(CoAcctQueryService.normalize(acctNo));
    }

    /** 逐字段差异 (字段序照前端 CO_ACCT_FIELDS), 无差异返回空表且不落留痕行 */
    private List<Map<String, String>> diff(CoAccountEntity exist, String payer, String bank,
            String acctNo, String kind) {
        List<Map<String, String>> out = new ArrayList<>();
        addDiff(out, FinConstants.LABEL_PAYER, text(exist.getPayer()), payer);
        addDiff(out, FinConstants.LABEL_BANK, text(exist.getBank()), bank);
        addDiff(out, FinConstants.LABEL_ACCT_NO, text(exist.getAcctNo()), acctNo);
        addDiff(out, FinConstants.LABEL_KIND, kindText(exist.getKind()), kind);
        return out;
    }

    private void addDiff(List<Map<String, String>> out, String field, String from, String to) {
        if (!Objects.equals(from, to)) {
            out.add(Map.of(FinConstants.FIELD, field, FinConstants.FROM, from, FinConstants.TO, to));
        }
    }

    /** 一行留痕: detail = 三元组 JSON (读侧宽容解析, CoAcctQueryService.logsByAccount) */
    private void insertLog(Long accountId, Map<String, String> trio, String who) {
        logMapper.insert(factory.acctLog(accountId, writeJson(trio), who));
    }

    /** 操作人显示名 (会话 nickname, 无会话兜底「系统」保 NOT NULL; ExpConfigWriteService 同款口径) */
    private String operator() {
        LoginPrincipal principal = sessionService.current();
        return principal == null ? OaConstants.SYSTEM_NAME : text(principal.nickname());
    }
}

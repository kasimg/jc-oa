package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.fin.FinConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.dto.FinCoAcctLogView;
import com.jc.oa.fin.dto.FinCoAcctView;
import com.jc.oa.fin.entity.BankAccountEntity;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.entity.CoAccountLogEntity;
import com.jc.oa.fin.entity.CoAccountEntity;
import com.jc.oa.fin.mapper.BankAccountMapper;
import com.jc.oa.fin.mapper.BankFlowMapper;
import com.jc.oa.fin.mapper.CoAccountLogMapper;
import com.jc.oa.fin.mapper.CoAccountMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.fin.mapping.FinMapping.kindText;
import static com.jc.oa.fin.mapping.FinMapping.parseMap;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.fin.mapping.FinMapping;
import com.jc.oa.common.base.OaTexts;
import java.util.stream.Collectors;

/**
 * 公司账户读服务 —— bootstrap coAccounts 键的唯一生产者,
 * 兼供写服务「写后整键」回读、查重与删除引用判定。
 *
 * <p>行形状照前端 {@code src/data/coaccts.ts} 逐键: id=CA&lt;主键&gt; / payer / bank / acctNo(原样带空格)
 * / kind(中文) / logs[{at,who,field,from,to}], 主行 id ASC、留痕 id DESC (新留痕在前, 对齐前端
 * unshift 语义)。V18 把「字段/原值→新值」收在单列 detail 里, 本仓落 JSON (写侧 writeJson),
 * 读侧宽容解析: 坏 JSON 不炸读, field 退显原文供后人辨认。</p>
 *
 * <p>删除引用判定沿用前端口径适配 (diff-R15 §5): 本仓 bank_flow 没有「对方账号」列,
 * 折成「主体 · 银行」判 —— 全部 live 流水经我方账户反查出 (主体, 银行) 集合, 命中即拦删;
 * 我方账户反解不到的流水行不贡献引用 (前端 BANK_ACCOUNTS.find 不到不 push 同构)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class CoAcctQueryService {

    /** 留痕时间格式: 与前端 stamp 的 'YYYY-MM-DD HH:mm:ss' 同形 (ProjectMapping.DATE_TIME 同款) */

    private final CoAccountMapper accountMapper;
    private final CoAccountLogMapper logMapper;
    private final BankFlowMapper flowMapper;
    private final BankAccountMapper bankAccountMapper;

    /** CA1 → 主键; 非 CA 形态/非数字 → null (调用方折 COA-0005, 同 ExpQueryService.noteMapId) */
    public static Long coAcctId(String code) {
        String trimmed = OaTexts.trim(code);
        if (!trimmed.startsWith(FinConstants.CO_ACCT_PREFIX)) {
            return null;
        }
        return OaTexts.longOr(trimmed.substring(2), null);
    }

    /** bootstrap 用: live 账户全量, id ASC (前端「插入序倒序」的展示序由页面自己翻) */
    public List<Map<String, Object>> coAccounts() {
        return coAcctViews().stream().map(FinMapping::toMap).collect(Collectors.toList());
    }

    /** live 账户全量 record 版 (写端点「整键覆写」返回共用) */
    public List<FinCoAcctView> coAcctViews() {
        Map<Long, List<FinCoAcctLogView>> logs = logsByAccount();
        return accountMapper.selectList(Wrappers.<CoAccountEntity>lambdaQuery()
                .orderByDesc(CoAccountEntity::getCreatedAt).orderByDesc(CoAccountEntity::getId))
                .stream().map(a -> new FinCoAcctView(FinConstants.CO_ACCT_PREFIX + a.getId(), text(a.getPayer()),
                        text(a.getBank()), text(a.getAcctNo()), kindText(a.getKind()),
                        logs.getOrDefault(a.getId(), new ArrayList<>())))
                .collect(Collectors.toList());
    }

    /** live 主行 (软删行 @TableLogic 自动挡掉); 定位不到 = null */
    public CoAccountEntity liveRow(Long pk) {
        return pk == null ? null : accountMapper.selectById(pk);
    }

    /** live 行的归一化账号集合 (查重判据: 去空格横线后比, 前端 coAcctNorm 同函数) */
    public Set<String> normalizedNos() {
        Set<String> out = new LinkedHashSet<>();
        for (CoAccountEntity row : accountMapper.selectList(null)) {
            out.add(normalize(row.getAcctNo()));
        }
        return out;
    }

    /** 引用面: 「主体|银行」键集合 —— 全部 live 流水经 bank_account 反查 (删除拦截判据) */
    public Set<String> flowRefs() {
        Map<Long, String[]> byAccountId = new LinkedHashMap<>();
        for (BankAccountEntity a : bankAccountMapper.selectList(null)) {
            byAccountId.put(a.getId(), new String[] {text(a.getPayer()), text(a.getBank())});
        }
        Set<String> out = new LinkedHashSet<>();
        for (BankFlowEntity f : flowMapper.selectList(null)) {
            String[] ref = f.getBankAccountId() == null ? null : byAccountId.get(f.getBankAccountId());
            if (ref != null) {
                out.add(ref[0] + FinConstants.SEP_BAR + ref[1]);
            }
        }
        return out;
    }

    /** 单值归一化: 去空格与横线 (前端 coAcctNorm: replace(/[\s-]/g, '')) */
    public static String normalize(String no) {
        return text(no).replaceAll(FinConstants.RE_NORMALIZE_NO, EMPTY);
    }

    /** 留痕按主行分组: account_id → [{at,who,field,from,to}], 组内 id DESC (新在前) */
    private Map<Long, List<FinCoAcctLogView>> logsByAccount() {
        Map<Long, List<FinCoAcctLogView>> out = new LinkedHashMap<>();
        for (CoAccountLogEntity log : logMapper.selectList(
                Wrappers.<CoAccountLogEntity>lambdaQuery().orderByDesc(CoAccountLogEntity::getId))) {
            String at = log.getCreatedAt() == null ? EMPTY : OaTime.DATE_TIME.format(log.getCreatedAt());
            String who = text(log.getOperatorName());
            Map<String, Object> trio = parseMap(log.getDetail());
            if (trio.isEmpty()) {
                // detail 非 JSON: 原文进 field, from/to 空串 (老链兜底同形)
                out.computeIfAbsent(log.getAccountId(), k -> new ArrayList<>())
                        .add(new FinCoAcctLogView(at, who, text(log.getDetail()), EMPTY, EMPTY));
            } else {
                out.computeIfAbsent(log.getAccountId(), k -> new ArrayList<>())
                        .add(new FinCoAcctLogView(at, who, text((String) trio.get(FinConstants.FIELD)),
                                text((String) trio.get(FinConstants.FROM)), text((String) trio.get(FinConstants.TO))));
            }
        }
        return out;
    }
}

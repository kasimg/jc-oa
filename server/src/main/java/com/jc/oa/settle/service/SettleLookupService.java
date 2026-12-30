package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;

/**
 * 结算读侧的跨域索引装载 (SettleQueryService 类上限 300 行 §2.6-2 逼出来的另一半天井)。
 * 都是「别的表的 id→名字」: 项目 code 喂 proj 列 (既有), 登录账号喂 的审批账号
 * (steps[].acct / logs[].acct / genAcct)。批量读走全量索引一次装载, 逐行装配走单行反查
 * (与 billRowOf 里的 costNode/applies 同粒度)。
 */
@Component
@RequiredArgsConstructor
class SettleLookupService {

    private final SettleProjectRefMapper projectMapper;
    private final SettleRefMapper refMapper;
    private final SettleBillApplyMapper billApplyMapper;

    /** 项目 id→code 全量索引 (读侧 proj 反查; 项目量级小, 一次装载) */
    Map<Long, String> projectCodes() {
        Map<Long, String> projs = new LinkedHashMap<>();
        for (SettleProjectRefMapper.PrjCodeRef row : projectMapper.codeIndex()) {
            if (row.pid() != null && row.pcode() != null) {
                projs.putIfAbsent(row.pid(), row.pcode());
            }
        }
        return projs;
    }

    /** 项目 code→name 全量索引 (写侧留痕项目名快照用; 项目量级小, 一次装载) */
    Map<String, String> projectNamesByCode() {
        Map<String, String> names = new LinkedHashMap<>();
        for (SettleProjectRefMapper.ScopeRef row : projectMapper.scopeIndex()) {
            if (OaTexts.hasText(row.pcode())) {
                names.putIfAbsent(OaTexts.text(row.pcode()), OaTexts.text(row.pname()));
            }
        }
        return names;
    }

    /**
     * 结算单 → 所挂申请的项目 code 并集 (批量, 不 N+1; 数据域页签权限 2026-12-17):
     * settleBills 行裁 RowProjectIdsView 与 settleMonths 可见项目口径共用; 一单多申请取并集,
     * 无申请/项目 code 查无 → 该单不在表里 (不命中)。
     */
    Map<Long, List<String>> billProjectCodes() {
        Map<Long, String> codes = projectCodes();
        Map<Long, List<String>> out = new LinkedHashMap<>();
        for (SettleBillApplyMapper.BillProjectRef row : billApplyMapper.billProjectIds()) {
            String code = row.projectId() == null ? null : codes.get(row.projectId());
            if (row.billId() == null || !OaTexts.hasText(code)) {
                continue;
            }
            List<String> list = out.computeIfAbsent(row.billId(), k -> new ArrayList<>());
            if (!list.contains(code)) {
                list.add(code);
            }
        }
        return out;
    }

    /** 供应商 id→显示名 全量索引 (B6 Q-C: settleApplies/settleBills 行内 supplierName 服务端解析;
     *  悬空 id 由装配侧 getOrDefault 兜空串) */
    Map<Long, String> supplierNames() {
        Map<Long, String> sups = new LinkedHashMap<>();
        for (SettleRefMapper.SupNameRef row : refMapper.supplierNames()) {
            if (row.sid() != null && row.sname() != null && !row.sname().isBlank()) {
                sups.putIfAbsent(row.sid(), row.sname());
            }
        }
        return sups;
    }

    /** 供应商 id→框架协议号当前值 (D16: 结算单行内 agreementNo 与下载件同源; 空值也入表,
     *  装配侧 firstNonBlank 回退单据快照) */
    Map<Long, String> agreementNos() {
        Map<Long, String> agrees = new LinkedHashMap<>();
        for (SettleRefMapper.SupAgreeRef row : refMapper.supplierAgreements()) {
            if (row.sid() != null) {
                agrees.putIfAbsent(row.sid(), OaTexts.text(row.ano()));
            }
        }
        return agrees;
    }

    /**
     * sys_user.id→登录账号 全量索引 (/ 0924-2#4「展示实际审批人而不只是角色」)。
     * 账号不另存一列 —— 留痕行的 created_by 本就是「哪个会话主体写的」(OaMetaObjectHandler 从
     * OperatorHolder 填、禁前端传), 这里只把它反查成人能认的登录名, 于是零 migration。
     * 不判启用: 已停用的账号当年照样批过单, 把人和停用状态一起抹掉就不是留痕了。
     */
    Map<Long, String> accounts() {
        Map<Long, String> accts = new LinkedHashMap<>();
        for (SettleRefMapper.AcctRef row : refMapper.accountIndex()) {
            if (row.uid() != null && row.u() != null) {
                accts.putIfAbsent(row.uid(), row.u());
            }
        }
        return accts;
    }

    /** 批量索引里取一个 created_by 的账号; 无该列值 (历史行) 或索引里没有 → "" (前端显「—」, 不猜) */
    static String acctOf(Map<Long, String> index, Long createdBy) {
        return createdBy == null ? EMPTY : OaTexts.text(index.get(createdBy));
    }

    /** 单行反查 (结算单生成人 generated_by): 缺值 / 账号已删 → "" */
    String accountName(Long userId) {
        return userId == null ? EMPTY : OaTexts.text(refMapper.usernameById(userId));
    }

    /** 已开通门户账号的供应商 id 集合 (结算申请行 supAccount 判据)。前端提交硬前置吃这一格,
     *  不再靠 PM 拉 /sysadmin/users —— 那个端点要 user.manage, PM 403 拿到空表会把有号的判成没号。 */
    Set<Long> supplierIdsWithAccount() {
        return new LinkedHashSet<>(refMapper.supplierIdsWithAccount());
    }
}

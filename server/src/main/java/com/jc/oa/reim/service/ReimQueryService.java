package com.jc.oa.reim.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.reim.dto.ReimLogView;
import com.jc.oa.reim.dto.ReimbursementsRowView;
import com.jc.oa.reim.dto.ReimRowView;
import com.jc.oa.reim.entity.ReimLogEntity;
import com.jc.oa.reim.entity.ReimbursementEntity;
import com.jc.oa.reim.mapper.ReimExpRefMapper;
import com.jc.oa.reim.mapper.ReimLogMapper;
import com.jc.oa.reim.mapper.ReimMapper;
import com.jc.oa.reim.mapper.ReimProjectRefMapper;
import com.jc.oa.reim.mapper.ReimUserRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.reim.ReimConstants;
import com.jc.oa.reim.ReimErrorCode;
import com.jc.oa.reim.mapping.ReimMapping;

/**
 * 报销读服务 —— bootstrap tables.reimbursements 的唯一生产者 (契约 §1), 聚合嵌套全在行内。
 *
 * <p>组装规则 (严格照契约 §1 表格): id=code 直出、account 由 person_name 昵称反查 username、
 * month 由 created_at 派生 yyyy-MM、state 五态中文、feeType 未知值回退非项目费用、
 * proj/node 跨表 code 反查、payAt 直出 yyyy-MM-dd、rdCat/rdProj 恒 ""、logs 时间正序 (A8)。
 * 排序 (A8): created_at DESC, id DESC (列表页顶部最新)。</p>
 *
 * <p>两个「账号」不是一件事，不许互相覆盖 (与结算单上 acct=收款账号快照同类的命名碰撞):
 * 行级 {@code account} 是<b>申请人</b>的登录名（由 person_name 昵称反查，既有口径）；
 * {@code logs[].acct} 是<b>点这一格按钮那个会话</b>的登录名（读留痕行自己的 created_by，）。
 * 报销没有门户自报那一格（who 恒等于会话显示名），所以两条腿在同一次点击上才会相等。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ReimQueryService {

    private final ReimMapper reimMapper;
    private final ReimLogMapper logMapper;
    private final ReimUserRefMapper userRefMapper;
    private final ReimExpRefMapper expRefMapper;
    private final ReimProjectRefMapper projectMapper;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;
    private final ProjectRowsSource projectRows;

    /** bootstrap 用: 全量报销单聚合行 (注解 View 直出, FA2 面 5), created_at DESC, id DESC */
    public List<ReimRowView> rows() {
        List<ReimbursementEntity> reims = reimMapper.selectList(Wrappers.<ReimbursementEntity>lambdaQuery()
                .orderByDesc(ReimbursementEntity::getCreatedAt).orderByDesc(ReimbursementEntity::getId));
        if (reims.isEmpty()) {
            return new ArrayList<>();
        }
        View v = loadView(reims.stream().map(ReimbursementEntity::getId).toList());
        return reims.stream().map(r -> rowOf(r, v)).collect(Collectors.toList());
    }

    /**
     * 报销页签行集 (GET /api/reimTabs?tab=): 值域闸 REIM-0009 + 点闸 REIM-0010
     * (act:reim.tab.<签>) + 按签裁行: all 全量; mine 签在有 act:reim.tab.all 点时按本人发起
     * (userId 优先, 空回落 personName), 无 all 点角色回退旧「关联项目」可见集 (ADR 0028)。
     */
    public List<ReimbursementsRowView> tabRows(String tab) {
        String key = tabKey(tab);
        if (!pointGate.holds(String.format(ReimConstants.FMT_REIM_TAB_POINT, key))) {
            throw ReimErrorCode.TAB_FORBIDDEN.of();
        }
        if (ReimConstants.TAB_ALL.equals(key)) {
            return listRows();
        }
        return pointGate.holds(ReimConstants.REIM_TAB_ALL_POINT) ? mineListRows() : projectScoped(listRows());
    }

    /**
     * 老读口同源收口 (GET /api/reimbursements): 持 act:reim.tab.all 返回全量;
     * 否则按旧基线「关联项目」规则裁行 (proj ∈ 项目页签可见项目); 无项目页签点返回空集 (ADR 0028)。
     */
    public List<ReimbursementsRowView> scopedListRows() {
        if (pointGate.holds(ReimConstants.REIM_TAB_ALL_POINT)) {
            return listRows();
        }
        return projectScoped(listRows());
    }

    /** 旧基线 projectScopeKeys 口径: 行 proj 命中项目页签可见项目即出 */
    private List<ReimbursementsRowView> projectScoped(List<ReimbursementsRowView> rows) {
        Set<String> visible = ProjectTabScopeRules.visibleProjectIds(projectRows.projectRows(),
                roleViews.current().nickname(), pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS));
        return rows.stream().filter(r -> ScopeRules.deriveInScopeAny(r, visible)).toList();
    }

    private List<ReimbursementsRowView> mineListRows() {
        Long userId = ActorUtils.idOrNull();
        String nick = roleViews.current().nickname();
        List<ReimbursementEntity> reims = reimMapper.selectList(Wrappers.<ReimbursementEntity>lambdaQuery()
                .orderByDesc(ReimbursementEntity::getCreatedAt).orderByDesc(ReimbursementEntity::getId))
                .stream()
                .filter(r -> mineMatch(r, userId, nick))
                .toList();
        if (reims.isEmpty()) {
            return List.of();
        }
        View v = loadView(reims.stream().map(ReimbursementEntity::getId).toList());
        return ReimbursementsRowView.ofAll(reims.stream().map(r -> rowOf(r, v)).toList());
    }

    private static boolean mineMatch(ReimbursementEntity r, Long userId, String nick) {
        if (r.getUserId() != null) {
            return userId != null && r.getUserId().equals(userId);
        }
        return OaTexts.hasText(nick) && nick.equals(r.getPersonName());
    }

    private static String tabKey(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null || !ReimConstants.REIM_TABS.contains(value)) {
            throw ReimErrorCode.TAB_INVALID.of();
        }
        return value;
    }

    /** 各反查索引 + 留痕一次装载 (rows 全量跑批不 N+1) */
    private View loadView(List<Long> ids) {
        Map<String, String> accounts = new LinkedHashMap<>();
        for (ReimUserRefMapper.NickRef row : userRefMapper.accounts()) {
            if (row.nick() != null && row.uname() != null && !row.nick().isBlank()) {
                accounts.putIfAbsent(row.nick(), row.uname());
            }
        }
        Map<Long, String> projs = new LinkedHashMap<>();
        Map<Long, String> projNames = new LinkedHashMap<>();
        for (ReimProjectRefMapper.PrjCodeRef row : projectMapper.codeIndex()) {
            if (row.pid() != null && row.pcode() != null) {
                projs.put(row.pid(), row.pcode());
                projNames.put(row.pid(), OaTexts.text(row.pname()));
            }
        }
        Map<Long, String> nodes = new LinkedHashMap<>();
        for (ReimExpRefMapper.IdCodeRef node : expRefMapper.codeIndex()) {
            nodes.put(node.id(), node.code());
        }
        // / 0924-2#4: 留痕行的 created_by 就是「哪个会话点的这一格」, 反查成登录名随链下发
        return new View(accounts, projs, projNames, nodes, logsOf(ids, approverAccounts()));
    }

    /**
     * sys_user.id→登录名 全量索引。账号不另存一列 —— created_by 本就是「哪个会话主体写的这行」
     * (OaMetaObjectHandler 从会话填、禁前端传), 这里只把它反查成人能认的登录名, 于是零 migration。
     * 不判启用: 已停用的账号当年照样批过单，把人和停用状态一起抹掉就不是留痕了 (只过滤 deleted)。
     */
    private Map<Long, String> approverAccounts() {
        Map<Long, String> accts = new LinkedHashMap<>();
        for (ReimUserRefMapper.AcctRef row : userRefMapper.accountIndex()) {
            if (row.uid() != null && row.u() != null) {
                accts.putIfAbsent(row.uid(), row.u());
            }
        }
        return accts;
    }

    /** 留痕按 reimId 分桶、id 正序 (A8); 每条带 acct —— 缺 created_by (历史/演示档) 与账号已删都归 ""，
     */
    private Map<Long, List<ReimLogView>> logsOf(List<Long> ids, Map<Long, String> accts) {
        Map<Long, List<ReimLogView>> logs = new LinkedHashMap<>();
        for (ReimLogEntity log : logMapper.selectList(Wrappers.<ReimLogEntity>lambdaQuery()
                .in(ReimLogEntity::getReimId, ids).orderByAsc(ReimLogEntity::getId))) {
            logs.computeIfAbsent(log.getReimId(), k -> new ArrayList<>()).add(new ReimLogView(
                    ReimMapping.dateTime(log.getCreatedAt()),
                    OaTexts.text(log.getOperatorName()),
                    log.getCreatedBy() == null ? EMPTY
                            : OaTexts.text(accts.get(log.getCreatedBy())),
                    OaTexts.text(log.getDetail())));
        }
        return logs;
    }

    /** 单行聚合 (契约 §1 逐键; 私有视图闭包供 rows/rowOf 共用) */
    private ReimRowView rowOf(ReimbursementEntity r, View v) {
        return new ReimRowView(OaTexts.text(r.getCode()),
                r.getVer() == null ? 1 : r.getVer(),
                OaTexts.text(r.getPersonName()),
                v.accounts.getOrDefault(OaTexts.text(r.getPersonName()), EMPTY),
                OaTexts.text(r.getDept()), OaTexts.text(r.getReason()),
                OaTexts.text(r.getPayNote()), ReimMapping.feeTypeText(r.getFeeType()),
                r.getProjectId() == null ? EMPTY : v.projs.getOrDefault(r.getProjectId(), EMPTY),
                r.getProjectId() == null ? EMPTY : v.projNames.getOrDefault(r.getProjectId(), EMPTY),
                ReimMapping.outNum(r.getAmount()), ReimMapping.stateText(r.getState()),
                ReimMapping.month(r.getCreatedAt()), ReimMapping.date(r.getOccurredOn()),
                OaTexts.text(r.getAttributionMonth()),
                r.getNodeId() == null ? EMPTY : v.nodes.getOrDefault(r.getNodeId(), EMPTY),
                ReimMapping.date(r.getPaidOn()), EMPTY, EMPTY,
                v.logs.getOrDefault(r.getId(), new ArrayList<>()),
                new ArrayList<>(ReimMapping.parseFiles(r.getInvFiles())),
                r.getApprovalFormId());
    }

    /** 读端点用: 列表行包 = rows() 同一查询的行 View 映射 (B8b Q-6, 砍 account/rdCat/rdProj 三零消费死键) */
    public List<ReimbursementsRowView> listRows() {
        return ReimbursementsRowView.ofAll(rows());
    }

    /** 一次装载结果 (accounts=昵称→用户名, projs/projNames=id→code/项目名, nodes=id→code, logs=reimId→正序留痕)。
     */
    private static final class View {
        final Map<String, String> accounts;
        final Map<Long, String> projs;
        final Map<Long, String> projNames;
        final Map<Long, String> nodes;
        final Map<Long, List<ReimLogView>> logs;

        private View(Map<String, String> accounts, Map<Long, String> projs,
                Map<Long, String> projNames, Map<Long, String> nodes, Map<Long, List<ReimLogView>> logs) {
            this.accounts = accounts;
            this.projs = projs;
            this.projNames = projNames;
            this.nodes = nodes;
            this.logs = logs;
        }
    }
}

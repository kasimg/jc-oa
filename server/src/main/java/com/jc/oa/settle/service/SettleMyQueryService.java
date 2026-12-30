package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.MySettleAppliesView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算记录按发起人隔离读服务 (GET /api/mySettleApplies): mine = 发起人本人
 * ({@link SettleMapping#isInitiator} 账号 id 优先, created_by 为空的历史行才回落姓名快照),
 * pending = 当前轮到自己审的单 (复用 {@link SettleQueryService#approveActionsOf} 的行级资格:
 * 商务走项目商务负责人名单, 总经办/财务走权限点), admin = 全量行 (allVisible)。
 * 非管理员行集 = mine ∪ pending, 无第三来源; 同一行可两桶同现。
 *
 * <p>本键 policy scope=serverFiltered: 行集在服务内定, 收窄链不再叠 mine 裁行; 供应商会话由
 * denyBases 整键拦 (rows=null)。行装配走 {@link SettleQueryService#viewsOf}, 与 /api/settleApplies
 * 同一套 (SettleApplyView 形状零漂移), 原读口 scope/响应不动。</p>
 *
 * <p>数据域页签权限刀 (2026-12-17): {@code ?tab=mine|pending|biz|all} (缺省 mine 兼容 App 无参调用) ——
 * 每签一个服务端裁行分支: mine = 发起人 (created_by 比账号 id, 空/悬空回落 initiator_name 姓名兜底) /
 * pending = 当前身份有审批资格 (approveActionsOf 非空) / biz = 全状态按登录昵称严格匹配项目商务负责人
 * 名单 (admin 不豁免, 项目名单一次批量取) / all = 全量 (需 act:settle.record.all, 无点 STL-0037);
 * 未知 tab STL-0038。mine/pending/biz 单号桶与 allVisible 照旧下发。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleMyQueryService {

    private final SettleQueryService query;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;
    private final SettleBizApproveGate bizGate;

    /** 结算记录隔离行集 (?tab=): rows 按签裁行 + mine/pending/biz 单号桶 + allVisible (供应商会话由 ReadGate 整键不发) */
    public MySettleAppliesView myApplies(String tab) {
        String key = tabKey(tab);
        if (SettleConstants.TAB_ALL.equals(key) && !pointGate.holds(SettleConstants.RECORD_ALL_POINT)) throw SettleErrorCode.TAB_FORBIDDEN.of();
        RoleView me = roleViews.current();
        boolean admin = PermissionConstants.ADMIN.equals(me.base());
        List<SettleApplyEntity> rows = query.visibleApplyRows();
        Set<Long> myBizProjects = query.bizProjectsOf(rows, me.nickname(), admin);
        Set<Long> bizProjects = bizOwnedProjects(rows, me.nickname());
        Set<Long> accountIds = query.accountIds();
        Long actorId = ActorUtils.idOrNull();
        String meName = SettleSession.currentName();
        List<String> mine = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        List<String> biz = new ArrayList<>();
        List<SettleApplyEntity> visible = new ArrayList<>();
        for (SettleApplyEntity row : rows) {
            boolean isMine = SettleMapping.isInitiator(row, actorId, meName, accountIds);
            boolean isPending = !query.approveActionsOf(row, me, myBizProjects, admin).isEmpty();
            boolean isBiz = bizProjects.contains(row.getProjectId());
            if (isMine) {
                mine.add(row.getCode());
            }
            if (isPending) {
                pending.add(row.getCode());
            }
            if (isBiz) {
                biz.add(row.getCode());
            }
            if (tabMatch(key, isMine, isPending, isBiz)) {
                visible.add(row);
            }
        }
        return new MySettleAppliesView(query.viewsOf(visible), mine, pending, biz, admin);
    }

    /** 我负责的商务项目集 (biz 桶与 ?tab=biz): 全状态按登录昵称严格匹配项目名单, admin 不豁免; 项目一次批量查 */
    private Set<Long> bizOwnedProjects(List<SettleApplyEntity> rows, String nickname) {
        List<Long> projectIds = rows.stream().map(SettleApplyEntity::getProjectId)
                .filter(Objects::nonNull).distinct().toList();
        if (projectIds.isEmpty() || !OaTexts.hasText(nickname)) {
            return Set.of();
        }
        Map<Long, Set<String>> owners = bizGate.bizOwnersOf(projectIds);
        return owners.entrySet().stream().filter(e -> e.getValue().contains(nickname))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    /** 单签行谓词: mine=发起人 / pending=待我处理 / biz=我负责的商务 / all=全量 (点闸已过) */
    private static boolean tabMatch(String tab, boolean isMine, boolean isPending, boolean isBiz) {
        return switch (tab) {
            case SettleConstants.TAB_MINE -> isMine;
            case SettleConstants.TAB_PENDING -> isPending;
            case SettleConstants.TAB_BIZ -> isBiz;
            default -> true;
        };
    }

    /** tab 值域归一: 缺/空 = mine (App 无参调用兼容); 词表外 STL-0036 */
    private static String tabKey(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null) {
            return SettleConstants.TAB_MINE;
        }
        if (!SettleConstants.APPLY_TABS.contains(value)) throw SettleErrorCode.TAB_INVALID.of();
        return value;
    }
}

package com.jc.oa.settle.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算申请草稿访问边界单源 (ADR-0022): 供应商会话永不可见/不可写;
 * 内部会话 (含 admin 无豁免) 仅保存人本人可见/可操作, 归属复用 SettleMapping.isInitiator 四参判据.
 */
@Component
@RequiredArgsConstructor
public class SettleDraftGuard {

    private final RoleViewSource roleViews;
    private final SettleLookupService lookup;

    /** 过滤列表中的他人草稿; 列表无草稿时直接原样返回, 不额外查询账号索引 */
    public List<SettleApplyEntity> filterVisible(List<SettleApplyEntity> rows) {
        boolean hasDraft = rows.stream()
                .anyMatch(r -> Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(r.getStatus()));
        if (!hasDraft) {
            return rows;
        }
        RoleView role = roleViews.current();
        boolean supplier = role == null || role.supplierSession();
        Long actorId = ActorUtils.idOrNull();
        String nickname = SettleSession.currentName();
        Set<Long> accounts = supplier ? Set.of() : lookup.accounts().keySet();
        return rows.stream()
                .filter(r -> SettleMapping.isDraftVisible(r, supplier, actorId, nickname, accounts))
                .toList();
    }

    /** 校验草稿保存人归属 (非草稿行放行; 非本人按不存在抛 STL-0001) */
    public void requireOwner(SettleApplyEntity row) {
        if (!Integer.valueOf(SettleConstants.APPLY_STATUS_DRAFT).equals(row.getStatus())) {
            return;
        }
        RoleView role = roleViews.current();
        boolean supplier = role == null || role.supplierSession();
        Set<Long> accounts = supplier ? Set.of() : lookup.accounts().keySet();
        if (!SettleMapping.isDraftVisible(row, supplier, SettleSession.currentId(),
                SettleSession.currentName(), accounts)) {
            throw SettleErrorCode.NOT_FOUND.of();
        }
    }
}

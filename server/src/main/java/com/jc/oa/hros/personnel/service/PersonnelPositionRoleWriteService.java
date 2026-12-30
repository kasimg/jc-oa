package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.PositionRoleSaveRequest;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.service.OrgPositionHistoryWriteService;
import com.jc.oa.hros.org.service.OrgPositionQueryService;
import com.jc.oa.system.sysadmin.service.PostRoleLinkWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位对应角色写服务 (刀2 联动 2026-11-01; 2026-11-07 域边界从严刀自 org 整体迁入:
 * 消费 system 门面的胶水归消费域 personnel, org 内核不再反向依赖业务域 —— 端点 URL、
 * 权限点、响应与留痕语义逐字不变)。
 * 红线校验与 sys_post_role 落表/留痕全在 {@link PostRoleLinkWriteService} 门面 (system 域);
 * 本服务补岗位域自己的变更留痕 (hros_position_history, 照改名/停启中文一句先例)。
 * 写闸 {@code act:org.position.role} (POSITION_ROLE_POINT, 点值常量继续从 org 常量类引,
 * personnel→org 合法) —— 与岗位编辑权分设, 仅管理员+总经办持有。
 */
@Service
@RequiredArgsConstructor
public class PersonnelPositionRoleWriteService {

    private final OrgPositionQueryService queryService;
    private final OrgPositionHistoryWriteService historyWriteService;
    private final PostRoleLinkWriteService postRoleLinkService;

    /** 保存对应角色 (roleKey 空 = 清映射), 回读岗位行视图 (带 postRoleName) */
    @Transactional
    public PositionView save(PositionRoleSaveRequest req) {
        String positionName = queryService.requireName(req.positionId());
        PostRoleLinkWriteService.MappingChange change = postRoleLinkService.saveMapping(
                req.positionId(), positionName, req.roleKey());
        if (change.changed()) {
            recordHistory(req.positionId(), change);
        }
        return queryService.viewById(req.positionId());
    }

    /** 岗位域留痕: 设值「X → Y」/ 清空「X → 无」 (操作人照 recordSaveHistory 先例写进正文) */
    private void recordHistory(long postId, PostRoleLinkWriteService.MappingChange change) {
        String actor = ActorUtils.nicknameOrSystem();
        String from = OaTexts.firstNonBlank(change.fromName(), OrgConstants.POSITION_ROLE_NONE);
        if (OaTexts.hasText(change.toName())) {
            historyWriteService.record(postId, String.format(
                    OrgConstants.HISTORY_POSITION_ROLE_SET, actor, from, change.toName()));
        } else {
            historyWriteService.record(postId, String.format(
                    OrgConstants.HISTORY_POSITION_ROLE_CLEAR, actor, from));
        }
    }
}

package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.PositionMergeRequest;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位合并写服务 (原站 job_title/merge, §7.3 seq=256~257): 目标岗位保留, 源岗位对外消失。
 * 与部门合并「只迁人、源保留」相反, 这里源岗位删除, 因此:
 * ① 源岗位的汇报关系边先摘除并刷新对方快照, 不留悬空关系;
 * ② 源岗位员工全部改挂目标岗位 —— 员工表由人事域监听 {@link OrgPositionMergeNotifier}
 *    在自身事务内更新 (主数据禁物理 DELETE, 源岗位逻辑删后读口不可见);
 * ③ 在目标岗位写一条「X 并入 Y」留痕。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionMergeWriteService {

    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService queryService;
    private final OrgPositionRelationWriteService relationWriteService;
    private final OrgPositionHistoryWriteService historyWriteService;
    private final OrgPositionMergeNotifier mergeNotifier;

    /** POST /api/org/position/merge: 双岗须存在且不相同 */
    @Transactional
    public void merge(PositionMergeRequest req) {
        OrgPositionEntity src = requirePosition(req.srcId());
        OrgPositionEntity dest = requirePosition(req.destId());
        if (src.getId().equals(dest.getId())) {
            throw OrgErrorCode.POSITION_MERGE_SELF.of();
        }
        relationWriteService.detach(src.getId());
        mergeNotifier.publish(src.getId(), dest.getId());
        positionMapper.deleteById(src.getId());
        historyWriteService.record(dest.getId(), String.format(OrgConstants.HISTORY_POSITION_MERGE,
                ActorUtils.nicknameOrSystem(), OaTexts.text(src.getName()),
                OaTexts.text(dest.getName())));
    }

    private OrgPositionEntity requirePosition(String rawId) {
        return OrgErrorCode.POSITION_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
    }
}

package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.OrgChangeHistoryView;
import com.jc.oa.hros.org.entity.OrgPositionHistoryEntity;
import com.jc.oa.hros.org.mapper.OrgPositionHistoryMapper;
import com.jc.oa.hros.org.mapping.OrgPositionMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位变更记录读服务 (GET /api/org/position/history?id=)。
 * 行形态与部门 history 一致: content 中文一句 + addDt 毫秒; 时间倒序 (同毫秒再按 id 倒序)。
 * 岗位查无 (含已删 / 非数字) 即 ORG-1021。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgPositionHistoryQueryService {

    private final OrgPositionHistoryMapper historyMapper;
    private final OrgPositionQueryService queryService;

    public List<OrgChangeHistoryView> history(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        OrgErrorCode.POSITION_NOT_FOUND.require(queryService.findOrNull(id));
        return historyMapper.selectList(Wrappers.<OrgPositionHistoryEntity>lambdaQuery()
                        .eq(OrgPositionHistoryEntity::getJobTitleId, id)
                        .orderByDesc(OrgPositionHistoryEntity::getCreatedAt)
                        .orderByDesc(OrgPositionHistoryEntity::getId))
                .stream().map(OrgPositionMapping::positionHistoryView).toList();
    }
}

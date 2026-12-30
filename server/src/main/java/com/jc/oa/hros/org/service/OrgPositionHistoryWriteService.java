package com.jc.oa.hros.org.service;

import com.jc.oa.hros.org.entity.OrgPositionHistoryEntity;
import com.jc.oa.hros.org.factory.OrgPositionFactory;
import com.jc.oa.hros.org.mapper.OrgPositionHistoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位变更留痕写服务 (hros_position_history, append-only 只插不改)。
 * 业务动作先落主表再调本服务补一行中文留痕; 操作人姓名由调用方写进正文 (照部门口先例)。
 */
@Service
@RequiredArgsConstructor
public class OrgPositionHistoryWriteService {

    private final OrgPositionHistoryMapper historyMapper;
    private final OrgPositionFactory factory;

    /** 单行留痕 (当前时刻) */
    @Transactional
    public void record(Long jobTitleId, String content) {
        OrgPositionHistoryEntity entity = factory.history(jobTitleId, content);
        historyMapper.insert(entity);
    }
}

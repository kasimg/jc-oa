package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.entity.OrgChangeHistoryEntity;
import com.jc.oa.hros.org.factory.OrgFactory;
import com.jc.oa.hros.org.mapper.OrgChangeHistoryMapper;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门变更留痕写服务 (只插不改): 业务动作先落主表再调本服务补一行中文留痕。
 * 同一动作批量节点 (停用整树) 由调用方传入同一个时间戳, 对齐原站「各节点留痕同毫秒」。
 */
@Service
@RequiredArgsConstructor
public class OrgChangeHistoryWriteService {

    private final OrgChangeHistoryMapper historyMapper;

    /** 单节点留痕 (当前时刻) */
    @Transactional
    public void record(Long departmentId, String content) {
        record(departmentId, content, OaTime.now());
    }

    /** 单节点留痕 (指定时间, 批量动作共用) */
    @Transactional
    public void record(Long departmentId, String content, LocalDateTime at) {
        OrgChangeHistoryEntity entity = OrgFactory.changeHistory(departmentId, content, at);
        historyMapper.insert(entity);
    }
}

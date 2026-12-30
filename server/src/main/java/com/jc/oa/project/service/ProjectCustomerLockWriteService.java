package com.jc.oa.project.service;

import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.mapper.PrjCustomerLockMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 所属客户永久锁定事实写服务 (ADR 0014): 生产事实首次出现时幂等落一行事实,
 * 与业务写入同事务 (失败整体回滚); 锁项目行供与换客户保存互斥.
 */
@Service
@RequiredArgsConstructor
public class ProjectCustomerLockWriteService {

    private final PrjProjectMapper projectMapper;
    private final PrjCustomerLockMapper lockMapper;
    private final PrjPricingMapper pricingMapper;

    /** 锁项目主档行 (select ... for update): 生产写入与换客户保存串行化, 避免旧客户事实被带过户 */
    @Transactional
    public void lockProjectRow(long projectId) {
        ProjectErrorCode.NOT_FOUND.require(projectMapper.lockById(projectId));
    }

    /** 幂等追记锁定事实 (同项目同类型只落一条) */
    @Transactional
    public void recordFact(long projectId, ProjectCustomerLockTypeEnum type, String source) {
        lockMapper.insertIfAbsent(projectId, type.code(), source, ActorUtils.idOrNull());
    }

    /** 当前仍存在正数完成量 (手填或遗留基线) 时补记事实, 覆盖存量/零化前的最后观测 */
    @Transactional
    public void recordManualDoneIfPositive(long projectId, String source) {
        if (pricingMapper.positiveDone(projectId)) {
            recordFact(projectId, ProjectCustomerLockTypeEnum.MANUAL_DONE, source);
        }
    }
}

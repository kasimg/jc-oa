package com.jc.oa.hros.contract.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.contract.EcontractErrorCode;
import com.jc.oa.hros.contract.dto.EcontractIdRequest;
import com.jc.oa.hros.contract.dto.EcontractSaveRequest;
import com.jc.oa.hros.contract.dto.EcontractView;
import com.jc.oa.hros.contract.entity.EcontractEntity;
import com.jc.oa.hros.contract.enums.EcontractStatusEnum;
import com.jc.oa.hros.contract.factory.EcontractFactory;
import com.jc.oa.hros.contract.mapper.EcontractMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 合同台账写服务 (台账桩): 登记/编辑合一 + 解除终态流转。
 * 编号未删行内唯一 (CON-1002, 编辑排除自身; DB partial unique 兜底);
 * 员工存在性走本域 RefMapper 反查 (CON-1005, 红线 D19b 禁注入 personnel 域 mapper);
 * 已解除 = 终态, 编辑与重复解除同拒 CON-1011 (〔台账桩裁剪〕无恢复/续签动作);
 * status 不经 save 请求口 — 登记恒履行中, 到期态读时现算 (V122 头注)。
 */
@Service
@RequiredArgsConstructor
public class EcontractWriteService {

    private final EcontractMapper contractMapper;
    private final EcontractQueryService queryService;
    private final EcontractFactory factory;

    /** 登记/编辑合一: id 空 = 登记; 回显详情 (展示态现算) */
    @Transactional
    public EcontractView save(EcontractSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        EcontractEntity current = id == null ? null
                : EcontractErrorCode.CONTRACT_NOT_FOUND.require(queryService.findContractOrNull(id));
        if (current != null && isTerminated(current)) {
            throw EcontractErrorCode.STATUS_FROZEN.of();
        }
        EcontractEntity entity = factory.contract(req);
        assertEmployeeExists(entity.getEmployeeId());
        assertNoDuplicate(entity.getContractNo(), current);
        if (current == null) {
            contractMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            entity.setStatus(current.getStatus());   // 解除态已由上方守卫拦下, 此处保留履行中真值
            contractMapper.updateById(entity);
        }
        return queryService.contractDetail(entity.getId());
    }

    /** 解除: 履行中 → 已解除 (终态; 重复解除拒 CON-1011) */
    @Transactional
    public EcontractView terminate(EcontractIdRequest req) {
        EcontractEntity current = EcontractErrorCode.CONTRACT_NOT_FOUND.require(
                queryService.findContractOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (isTerminated(current)) {
            throw EcontractErrorCode.STATUS_FROZEN.of();
        }
        contractMapper.update(null, Wrappers.<EcontractEntity>lambdaUpdate()
                .set(EcontractEntity::getStatus, EcontractStatusEnum.TERMINATED.code())
                .eq(EcontractEntity::getId, current.getId()));
        return queryService.contractDetail(current.getId());
    }

    /** 已解除判定 (DB 只存 1/4 两态, V122 CHECK 双钉) */
    private static boolean isTerminated(EcontractEntity c) {
        Integer status = c.getStatus();
        return status != null && status == EcontractStatusEnum.TERMINATED.code();
    }

    /** 编号未删行内唯一, 编辑排除自身 (CON-1002) */
    private void assertNoDuplicate(String contractNo, EcontractEntity self) {
        EcontractEntity hit = queryService.findByNo(contractNo);
        if (hit != null && (self == null || !hit.getId().equals(self.getId()))) {
            throw EcontractErrorCode.CONTRACT_NO_DUPLICATE.of(contractNo);
        }
    }

    /** 员工存在性闸 (CON-1005; 本域 RefMapper 反查, 出原 id 词面) */
    private void assertEmployeeExists(Long employeeId) {
        if (queryService.employeeNameOrNull(employeeId) == null) {
            throw EcontractErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
    }
}

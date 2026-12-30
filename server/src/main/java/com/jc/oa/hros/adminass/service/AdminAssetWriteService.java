package com.jc.oa.hros.adminass.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.adminass.AdminAssetErrorCode;
import com.jc.oa.hros.adminass.dto.AdminAssetIdRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetReceiveRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetSaveRequest;
import com.jc.oa.hros.adminass.dto.AdminAssetView;
import com.jc.oa.hros.adminass.entity.AdminAssetEntity;
import com.jc.oa.hros.adminass.enums.AdminAssetStatusEnum;
import com.jc.oa.hros.adminass.factory.AdminAssetFactory;
import com.jc.oa.hros.adminass.mapper.AdminAssetMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 行政台账写服务 (台账桩): 登记/编辑合一 + 报废/领用/归还三动作流转。
 * 编号未删行内唯一 (ADM-1002, 编辑排除自身; DB partial unique 兜底);
 * 员工存在性走本域 RefMapper 反查 (ADM-1004, 红线 D19b 禁注入 personnel 域 mapper);
 * 报废 = 终态, 编辑/领用/归还/重复报废同拒 ADM-1006 (〔台账桩裁剪〕无报废回退/处置单联动);
 * 状态流转前置不满足出当前态词面 (ADM-1005): 领用须闲置、归还须在用;
 * status/holder 只由动作口经 lambdaUpdate 写 (归还/报废清领用人 = 显式 set null,
 * 照 ApprovalWriteService.terminate 先例), save 不碰两列。
 */
@Service
@RequiredArgsConstructor
public class AdminAssetWriteService {

    private final AdminAssetMapper assetMapper;
    private final AdminAssetQueryService queryService;
    private final AdminAssetFactory factory;

    /** 登记/编辑合一: id 空 = 登记 (走 DB 默认闲置无领用人); 回显详情 */
    @Transactional
    public AdminAssetView save(AdminAssetSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AdminAssetEntity current = id == null ? null
                : AdminAssetErrorCode.ASSET_NOT_FOUND.require(queryService.findAssetOrNull(id));
        if (current != null && isScrapped(current)) {
            throw AdminAssetErrorCode.SCRAPPED_FROZEN.of();
        }
        AdminAssetEntity entity = factory.asset(req);
        assertNoDuplicate(entity.getAssetNo(), current);
        if (current == null) {
            assetMapper.insert(entity);
        } else {
            entity.setId(current.getId());   // status/holder 留 null = updateById 不覆盖保留原值
            assetMapper.updateById(entity);
        }
        return queryService.assetDetail(entity.getId());
    }

    /** 报废: 在用/闲置 → 报废 (终态, 清领用人; 重复报废拒 ADM-1006) */
    @Transactional
    public AdminAssetView scrap(AdminAssetIdRequest req) {
        AdminAssetEntity current = requireLiveAsset(req.id());
        assetMapper.update(null, Wrappers.<AdminAssetEntity>lambdaUpdate()
                .set(AdminAssetEntity::getStatus, AdminAssetStatusEnum.A_SCRAPPED.code())
                .set(AdminAssetEntity::getHolderEmployeeId, null)
                .eq(AdminAssetEntity::getId, current.getId()));
        return queryService.assetDetail(current.getId());
    }

    /** 领用: 闲置 → 在用 + 挂领用员工 (非闲置前置拒 ADM-1005; 员工缺失 ADM-1004) */
    @Transactional
    public AdminAssetView receive(AdminAssetReceiveRequest req) {
        AdminAssetEntity current = requireLiveAsset(req.id());
        if (statusOf(current) != AdminAssetStatusEnum.A_IDLE) {
            throw AdminAssetErrorCode.STATUS_TRANSITION_INVALID.of(
                    AdminAssetStatusEnum.textOf(current.getStatus()));
        }
        Long holder = factory.receiveHolder(req.employeeId());
        assertEmployeeExists(holder);
        assetMapper.update(null, Wrappers.<AdminAssetEntity>lambdaUpdate()
                .set(AdminAssetEntity::getStatus, AdminAssetStatusEnum.A_IN_USE.code())
                .set(AdminAssetEntity::getHolderEmployeeId, holder)
                .eq(AdminAssetEntity::getId, current.getId()));
        return queryService.assetDetail(current.getId());
    }

    /** 归还: 在用 → 闲置 + 清领用人 (非在用前置拒 ADM-1005) */
    @Transactional
    public AdminAssetView returnAsset(AdminAssetIdRequest req) {
        AdminAssetEntity current = requireLiveAsset(req.id());
        if (statusOf(current) != AdminAssetStatusEnum.A_IN_USE) {
            throw AdminAssetErrorCode.STATUS_TRANSITION_INVALID.of(
                    AdminAssetStatusEnum.textOf(current.getStatus()));
        }
        assetMapper.update(null, Wrappers.<AdminAssetEntity>lambdaUpdate()
                .set(AdminAssetEntity::getStatus, AdminAssetStatusEnum.A_IDLE.code())
                .set(AdminAssetEntity::getHolderEmployeeId, null)
                .eq(AdminAssetEntity::getId, current.getId()));
        return queryService.assetDetail(current.getId());
    }

    // ==== 内部闸 ====

    /** 动作口共用前置: 查无/非数字 ADM-1001 → 报废终态 ADM-1006 */
    private AdminAssetEntity requireLiveAsset(String rawId) {
        AdminAssetEntity current = AdminAssetErrorCode.ASSET_NOT_FOUND.require(
                queryService.findAssetOrNull(OrgIdUtils.parseOrNull(rawId)));
        if (isScrapped(current)) {
            throw AdminAssetErrorCode.SCRAPPED_FROZEN.of();
        }
        return current;
    }

    /** 报废判定 */
    private static boolean isScrapped(AdminAssetEntity a) {
        return statusOf(a) == AdminAssetStatusEnum.A_SCRAPPED;
    }

    /** 状态枚举化 (脏码/空 = null, 判定处自然不命中终态; DB CHECK 双钉下不会发生) */
    private static AdminAssetStatusEnum statusOf(AdminAssetEntity a) {
        return AdminAssetStatusEnum.ofCode(a.getStatus());
    }

    /** 编号未删行内唯一, 编辑排除自身 (ADM-1002) */
    private void assertNoDuplicate(String assetNo, AdminAssetEntity self) {
        AdminAssetEntity hit = queryService.findByNo(assetNo);
        if (hit != null && (self == null || !hit.getId().equals(self.getId()))) {
            throw AdminAssetErrorCode.ASSET_NO_DUPLICATE.of(assetNo);
        }
    }

    /** 员工存在性闸 (ADM-1004; 本域 RefMapper 反查, 出原 id 词面) */
    private void assertEmployeeExists(Long employeeId) {
        if (queryService.employeeNameOrNull(employeeId) == null) {
            throw AdminAssetErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
    }
}

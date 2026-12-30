package com.jc.oa.hros.org.service;

import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentMergeRequest;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门合并写服务: 照 §7.1 实测语义 —— 只把源部门在职员工改挂到目标部门,
 * 源部门原地保留启用、不写变更留痕 (与岗位/职务合并「源消失」相反)。
 * 员工改挂由人事域监听 {@link OrgDepartmentMergeNotifier} 完成, 本类不碰员工表。
 */
@Service
@RequiredArgsConstructor
public class OrgDepartmentMergeWriteService {

    private final OrgDepartmentQueryService queryService;
    private final OrgDepartmentMergeNotifier mergeNotifier;

    /** POST /api/org/department/merge: 源/目标须存在、不相同且均启用 */
    @Transactional
    public void merge(DepartmentMergeRequest req) {
        Long srcId = OrgIdUtils.parseOrNull(req.srcId());
        Long destId = OrgIdUtils.parseOrNull(req.destId());
        OrgDepartmentEntity src = requireDepartment(srcId);
        OrgDepartmentEntity dest = requireDepartment(destId);
        if (src.getId().equals(dest.getId())) {
            throw OrgErrorCode.DEPARTMENT_MERGE_SELF.of();
        }
        if (!isOpen(src) || !isOpen(dest)) {
            throw OrgErrorCode.DEPARTMENT_MERGE_STATUS_INVALID.of();
        }
        mergeNotifier.publish(src.getId(), dest.getId());
    }

    private OrgDepartmentEntity requireDepartment(Long id) {
        return OrgErrorCode.DEPARTMENT_NOT_FOUND.require(queryService.findOrNull(id));
    }

    private static boolean isOpen(OrgDepartmentEntity department) {
        return Integer.valueOf(OrgDepartmentStatusEnum.OPEN.code()).equals(department.getStatus());
    }
}

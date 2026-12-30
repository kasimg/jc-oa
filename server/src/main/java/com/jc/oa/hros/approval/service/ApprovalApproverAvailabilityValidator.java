package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批人可用性闸 (F 刀「审批人可用性校验」, 2026-11-11 拍板方案 A; 红线 I 节 24
 * 多行规则判断外置): 链物化完成、steps 落库前, 对链上全部 APPROVER 行 (去重保链序)
 * 一次批量 IN 查询判「账号启用 + 桥接员工在职」, 任一不可用即拒 APR-1129 并点名全部。
 * members 快照在流程保存时验证过可用, 离职/停用发生在之后, 物化时不再校验就会挂死档
 * (无人能批, 系统无转办, 存量只能撤单重发)。判据单源
 * ApprovalOrgRefMapper.approverAvailabilityBySysUserIds (ATT-1079 work_status 1~3 口径;
 * 无员工桥账号不判在职只判启用, admin/供应商门户号不误伤)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalApproverAvailabilityValidator {

    private final ApprovalOrgRefMapper orgRefMapper;

    /** 链级闸: APPROVER 行逐个判可用 (抄送行不拦, 离职抄送人只降级不挡单) */
    public void requireChainAvailable(List<ApprovalStepEntity> chain) {
        List<Long> approverIds = approverIdsOf(chain);
        if (approverIds.isEmpty()) {
            return;
        }
        Map<Long, ApprovalOrgRefMapper.ApproverAvailabilityRow> rows =
                orgRefMapper.approverAvailabilityBySysUserIds(approverIds).stream()
                        .collect(Collectors.toMap(
                                ApprovalOrgRefMapper.ApproverAvailabilityRow::sysUserId,
                                Function.identity(), (a, b) -> a));
        List<String> unavailable = new ArrayList<>();
        for (Long id : approverIds) {
            ApprovalOrgRefMapper.ApproverAvailabilityRow row = rows.get(id);
            if (row == null || !row.available()) {
                unavailable.add(row == null ? String.valueOf(id) : row.displayName());
            }
        }
        if (!unavailable.isEmpty()) {
            throw ApprovalErrorCode.APPROVER_UNAVAILABLE.of(
                    String.join(ApprovalConstants.TEXT_NAME_LIST_SEP, unavailable));
        }
    }

    /** APPROVER 行审批人 id 集 (去重保链序; CC 留痕行不参与) */
    private List<Long> approverIdsOf(List<ApprovalStepEntity> chain) {
        List<Long> ids = new ArrayList<>();
        for (ApprovalStepEntity s : chain) {
            if (Integer.valueOf(ApprovalNodeKindEnum.APPROVER.code()).equals(s.getNodeKind())
                    && !ids.contains(s.getApproverUserId())) {
                ids.add(s.getApproverUserId());
            }
        }
        return ids;
    }
}

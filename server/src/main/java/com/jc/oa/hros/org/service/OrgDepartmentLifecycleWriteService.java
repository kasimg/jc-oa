package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentCloseRequest;
import com.jc.oa.hros.org.dto.DepartmentOpenRequest;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.factory.OrgFactory;
import com.jc.oa.hros.org.mapper.OrgDepartmentMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门生命周期写服务: 停用整树 (进回收站) 与逐一还原。
 * 停用 = status 置 1 + close_date/close_reason 落库 + 每个启用节点各写一条留痕
 * (原站实测整树连带、同毫秒时间戳; 已停子节点幂等跳过, 不重复改写停用日期)。
 * 还原 = 单节点 status 置 2 + open_date 覆盖 + 清停用列; 父链未启用时拒绝 (原站未观测,
 * 沙箱裁量: 先还原上级再还原下级, 避免还原出的节点在启用树里成孤儿)。
 */
@Service
@RequiredArgsConstructor
public class OrgDepartmentLifecycleWriteService {

    private final OrgDepartmentMapper departmentMapper;
    private final OrgDepartmentQueryService queryService;
    private final OrgChangeHistoryWriteService historyWriteService;

    /** POST /api/org/department/close: close_date 必填、原因可空; 根节点已停用即 ORG-1016 */
    @Transactional
    public void close(DepartmentCloseRequest req) {
        OrgDepartmentEntity root = requireDepartment(req.id());
        if (isClosed(root)) {
            throw OrgErrorCode.DEPARTMENT_ALREADY_CLOSED.of();
        }
        LocalDate closeDate = OrgFactory.closeDate(req.closeDate());
        String closeReason = OaTexts.text(OaTexts.trim(req.closeReason()));
        String operator = ActorUtils.nicknameOrSystem();
        LocalDateTime at = OaTime.now();
        for (OrgDepartmentEntity node : queryService.subtree(root.getId())) {
            if (isClosed(node)) {
                continue;
            }
            departmentMapper.update(null, Wrappers.<OrgDepartmentEntity>lambdaUpdate()
                    .eq(OrgDepartmentEntity::getId, node.getId())
                    .set(OrgDepartmentEntity::getStatus, OrgDepartmentStatusEnum.CLOSED.code())
                    .set(OrgDepartmentEntity::getCloseDate, closeDate)
                    .set(OrgDepartmentEntity::getCloseReason, closeReason));
            historyWriteService.record(node.getId(), String.format(OrgConstants.HISTORY_CLOSE,
                    operator, OaTexts.text(node.getName()), OaTime.DATE.format(closeDate)), at);
        }
    }

    /** POST /api/org/department/open: 名称须与当前名一致; 父链须已启用; 逐个节点还原 */
    @Transactional
    public void open(DepartmentOpenRequest req) {
        OrgDepartmentEntity department = requireDepartment(req.id());
        if (!isClosed(department)) {
            throw OrgErrorCode.DEPARTMENT_NOT_CLOSED.of();
        }
        OrgFactory.requireSameName(req.name(), department.getName());
        LocalDate openDate = OrgFactory.openDate(req.openDate());
        assertParentChainOpen(department);
        departmentMapper.update(null, Wrappers.<OrgDepartmentEntity>lambdaUpdate()
                .eq(OrgDepartmentEntity::getId, department.getId())
                .set(OrgDepartmentEntity::getStatus, OrgDepartmentStatusEnum.OPEN.code())
                .set(OrgDepartmentEntity::getOpenDate, openDate)
                .set(OrgDepartmentEntity::getCloseDate, null)
                .set(OrgDepartmentEntity::getCloseReason, null));
        historyWriteService.record(department.getId(), String.format(OrgConstants.HISTORY_OPEN,
                ActorUtils.nicknameOrSystem(), OaTexts.text(department.getName()),
                OaTime.DATE.format(openDate)));
    }

    /** 父链上溯: 任一祖先不存在 (含已删) 或未启用即拒 (沙箱裁量, ORG-1053) */
    private void assertParentChainOpen(OrgDepartmentEntity department) {
        Map<Long, OrgDepartmentEntity> rows = queryService.rowsById();
        Long parentId = department.getParentId();
        while (parentId != null) {
            OrgDepartmentEntity parent = rows.get(parentId);
            if (parent == null || isClosed(parent)) {
                throw OrgErrorCode.DEPARTMENT_PARENT_NOT_OPEN.of();
            }
            parentId = parent.getParentId();
        }
    }

    private OrgDepartmentEntity requireDepartment(String rawId) {
        return OrgErrorCode.DEPARTMENT_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
    }

    private static boolean isClosed(OrgDepartmentEntity department) {
        return Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code()).equals(department.getStatus());
    }
}

package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.mapper.OrgDepartmentMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 部门写规则闸 (红线 I 节 24: 多行规则判断外置): 停用位/组织类型字典/父链环/边界不变式/编码唯一/删除四连。
 * 错误出口全走 OrgErrorCode, 闸序与原 service 方法体内判断顺序一致。
 */
@Component
@RequiredArgsConstructor
public class OrgDepartmentValidator {

    private final OrgDepartmentMapper departmentMapper;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgDepartmentQueryService queryService;
    private final OrgTypeQueryService typeQueryService;

    /** 停用位闸: 已停用部门只许走 open 还原, 不开放改名/改类型 (原站 30013 同义) */
    public void checkNotClosed(OrgDepartmentEntity current) {
        if (current != null && OrgDepartmentStatusEnum.ofCode(current.getStatus())
                == OrgDepartmentStatusEnum.CLOSED) {
            throw OrgErrorCode.DEPARTMENT_ALREADY_CLOSED.of();
        }
    }

    /** 组织类型字典闸: 类型键必须在字典内 (hros_org_type, ORG-1009) */
    public void checkCategoryExists(Integer category) {
        if (!typeQueryService.existsKey(category)) {
            throw OrgErrorCode.ORG_TYPE_NOT_FOUND.of();
        }
    }

    /** 删除四连闸: 未删子部门 → ORG-1002; 在职员工 (1/2/3) → ORG-1051; 负责人/分管领导挂人 (10208 兼任) → ORG-1052; 岗位挂靠 → ORG-1004 */
    public void checkDeletable(Long id, OrgDepartmentEntity department) {
        if (departmentMapper.selectCount(Wrappers.<OrgDepartmentEntity>lambdaQuery()
                .eq(OrgDepartmentEntity::getParentId, id)) > 0) {
            throw OrgErrorCode.DEPARTMENT_HAS_CHILDREN.of();
        }
        if (employeeRefMapper.existsActiveByDepartment(id)) {
            throw OrgErrorCode.DEPARTMENT_HAS_ACTIVE_EMPLOYEE.of();
        }
        if (department.getLeaderEmpId() != null || department.getBranchLeaderEmpId() != null) {
            throw OrgErrorCode.DEPARTMENT_LEADER_OCCUPIED.of();
        }
        if (positionMapper.selectCount(Wrappers.<OrgPositionEntity>lambdaQuery()
                .eq(OrgPositionEntity::getDepartmentId, id)) > 0) {
            throw OrgErrorCode.DEPARTMENT_HAS_POSITION.of();
        }
    }

    /** 上级 id 闸: 传了值但解析不出数字 = 非法 id, 与「查无上级」同码 (不新造口径) */
    public void checkParentIdValid(String rawParentId, Long parentId) {
        if (parentId == null && OaTexts.hasText(OaTexts.trim(rawParentId))) {
            throw OrgErrorCode.DEPARTMENT_NOT_FOUND.of();
        }
    }

    /** 父链环闸: 新父不得是自己或自己的后代 (ORG-1006, 防树成环) */
    public void checkParentNotSelfOrDescendant(Long parentId, Long selfId) {
        if (parentId == null || selfId == null) {
            return;
        }
        Map<Long, OrgDepartmentEntity> rows = queryService.rowsById();
        // 已访问集上溯: 库里既存环 (脏写) 时也要收敛, 不能死循环
        Set<Long> walked = new HashSet<>();
        OrgDepartmentEntity cursor = rows.get(parentId);
        while (cursor != null && walked.add(cursor.getId())) {
            if (cursor.getParentId() == null) {
                break;
            }
            if (cursor.getParentId().equals(selfId) || cursor.getId().equals(selfId)) {
                throw OrgErrorCode.DEPARTMENT_PARENT_INVALID.of();
            }
            cursor = rows.get(cursor.getParentId());
        }
    }

    /**
     * 编码唯一闸: serial_no 未删行内全租户查重 (§7.1 30009 语义); 编码可空, 空值不查重
     * (PG 唯一索引 NULL 互不相撞), 编辑排除自身。
     */
    public void checkSerialNoUnique(String serialNo, OrgDepartmentEntity self) {
        if (!OaTexts.hasText(serialNo)) {
            return;
        }
        var q = Wrappers.<OrgDepartmentEntity>lambdaQuery()
                .eq(OrgDepartmentEntity::getSerialNo, serialNo);
        if (self != null) {
            q.ne(OrgDepartmentEntity::getId, self.getId());
        }
        if (departmentMapper.selectCount(q) > 0) {
            throw OrgErrorCode.DEPARTMENT_CODE_EXISTS.of(serialNo);
        }
    }

    /**
     * 边界不变式闸 (permission-governance §12.3): 边界类型节点 (OrgConstants.BOUNDARY_CATEGORIES)
     * 的祖先链中不得再有边界节点 —— 新增挂载与编辑改挂走父链上溯查; 从非边界改成边界类型时
     * 连带查子孙 (子树可能已含边界)。已是边界的节点子树必然干净 (不变式), 免查。
     * merge 只挪员工不改树形, 无需守卫; Excel 导入不写 category 免覆盖。
     */
    public void checkBoundaryNotNested(OrgDepartmentEntity entity, OrgDepartmentEntity current) {
        if (!OrgConstants.BOUNDARY_CATEGORIES.contains(entity.getCategory())) {
            return;
        }
        Map<Long, OrgDepartmentEntity> rows = queryService.rowsById();
        // 父链上溯查边界祖先 (visited 防脏环, 同父链环闸)
        Set<Long> walked = new HashSet<>();
        OrgDepartmentEntity cursor = entity.getParentId() == null ? null : rows.get(entity.getParentId());
        while (cursor != null && walked.add(cursor.getId())) {
            if (OrgConstants.BOUNDARY_CATEGORIES.contains(cursor.getCategory())) {
                throw OrgErrorCode.DEPARTMENT_BOUNDARY_NESTED.of();
            }
            cursor = cursor.getParentId() == null ? null : rows.get(cursor.getParentId());
        }
        // 非边界 → 边界的类型翻转: 子树 (排除自身) 不得已有边界节点
        if (current != null && !OrgConstants.BOUNDARY_CATEGORIES.contains(current.getCategory())) {
            boolean childBoundary = queryService.subtree(current.getId()).stream()
                    .filter(row -> !row.getId().equals(current.getId()))
                    .anyMatch(row -> OrgConstants.BOUNDARY_CATEGORIES.contains(row.getCategory()));
            if (childBoundary) {
                throw OrgErrorCode.DEPARTMENT_BOUNDARY_NESTED.of();
            }
        }
    }
}

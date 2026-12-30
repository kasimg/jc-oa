package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.DepartmentSaveRequest;
import com.jc.oa.hros.org.dto.DepartmentView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.OrgSortRequest;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.factory.OrgFactory;
import com.jc.oa.hros.org.mapper.OrgDepartmentMapper;
import com.jc.oa.hros.org.mapping.OrgMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门写服务: 新增/编辑 (编码唯一 + 父链环校验 + 组织类型字典守卫)、删除二连校验、排序更新。
 * 失败一律 BizException (ORG-1xxx) → HTTP 200 + envelope; 逻辑删走 @TableLogic deleteById。
 */
@Service
@RequiredArgsConstructor
public class OrgDepartmentWriteService {

    private final OrgDepartmentMapper departmentMapper;
    private final OrgDepartmentQueryService queryService;
    private final OrgTypeQueryService typeQueryService;
    private final OrgChangeHistoryWriteService historyWriteService;
    private final OrgFactory factory;
    private final OrgDepartmentValidator departmentValidator;

    /** 新增/编辑合一: id 空 = 插入; 回读单行视图 (操作人由 OaMetaObjectHandler 落审计列) */
    @Transactional
    public DepartmentView save(DepartmentSaveRequest req) {
        Long selfId = OrgIdUtils.parseOrNull(req.id());
        OrgDepartmentEntity current = selfId == null ? null
                : OrgErrorCode.DEPARTMENT_NOT_FOUND.require(queryService.findOrNull(selfId));
        departmentValidator.checkNotClosed(current);
        Long parentId = resolveParent(req.parentId(), selfId);
        OrgDepartmentEntity entity = factory.department(req, parentId);
        departmentValidator.checkCategoryExists(entity.getCategory());
        departmentValidator.checkBoundaryNotNested(entity, current);
        departmentValidator.checkSerialNoUnique(entity.getSerialNo(), current);
        if (current == null) {
            entity.setStatus(OrgDepartmentStatusEnum.OPEN.code());
            entity.setOpenDate(openDateOrDefault(req.openDate()));
            departmentMapper.insert(entity);
            recordHistory(OrgConstants.HISTORY_CREATE, entity,
                    ActorUtils.nicknameOrSystem(), OaTexts.text(entity.getName()));
        } else {
            fillUnchangedColumns(entity, current, req);
            departmentMapper.updateById(entity);
            recordUpdateHistory(current, entity);
        }
        return OrgMapping.departmentView(
                OrgErrorCode.DEPARTMENT_NOT_FOUND.require(departmentMapper.selectById(entity.getId())),
                typeQueryService.nameByKey().get(entity.getCategory()));
    }

    /**
     * 删除前四连拦截: 有未删子部门 → ORG-1002; 有在职员工 (1/2/3) → ORG-1051;
     * 负责人/分管领导仍挂人 (兼任占用, 原站 10208 语义) → ORG-1052;
     * 有岗位挂靠 → ORG-1004; 全空才允许逻辑删。
     */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgDepartmentEntity department = OrgErrorCode.DEPARTMENT_NOT_FOUND.require(
                queryService.findOrNull(id));
        departmentValidator.checkDeletable(id, department);
        departmentMapper.deleteById(id);
    }

    /** 移动排序: 一期只更新 sort 值 (拖拽换位由前端算好目标序后提交) */
    @Transactional
    public void updateSort(OrgSortRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.DEPARTMENT_NOT_FOUND.require(queryService.findOrNull(id));
        OrgDepartmentEntity patch = new OrgDepartmentEntity();
        patch.setId(id);
        patch.setSort(req.sort());
        departmentMapper.updateById(patch);
    }

    /**
     * 编辑时请求缺省字段回带当前值: 未传 sort/isVirtual/category 不得被 Factory 缺省值
     * 覆盖 (save 是编辑合一入口, 未传 = 不改)。
     */
    private static void fillUnchangedColumns(OrgDepartmentEntity entity, OrgDepartmentEntity current,
            DepartmentSaveRequest req) {
        entity.setId(current.getId());
        entity.setStatus(current.getStatus());
        entity.setCloseDate(current.getCloseDate());
        entity.setCloseReason(current.getCloseReason());
        if (req.category() == null) {
            entity.setCategory(current.getCategory());
        }
        if (req.isVirtual() == null) {
            entity.setIsVirtual(current.getIsVirtual() != null && current.getIsVirtual());
        }
        if (req.sort() == null) {
            entity.setSort(current.getSort());
        }
        entity.setOpenDate(OaTexts.hasText(req.openDate())
                ? OrgFactory.openDate(req.openDate()) : current.getOpenDate());
    }

    /** 编辑留痕: 改名/改类型/改启用日期各落一句 (原站按变更维度分开记, 不合并成一条) */
    private void recordUpdateHistory(OrgDepartmentEntity current, OrgDepartmentEntity entity) {
        String operator = ActorUtils.nicknameOrSystem();
        if (!Objects.equals(current.getName(), entity.getName())) {
            recordHistory(OrgConstants.HISTORY_RENAME, entity, operator,
                    OaTexts.text(current.getName()), OaTexts.text(entity.getName()));
        }
        if (!Objects.equals(current.getCategory(), entity.getCategory())) {
            Map<Integer, String> names = typeQueryService.nameByKey();
            recordHistory(OrgConstants.HISTORY_TYPE, entity, operator,
                    names.getOrDefault(current.getCategory(), OaConstants.EMPTY),
                    names.getOrDefault(entity.getCategory(), OaConstants.EMPTY));
        }
        if (!Objects.equals(current.getOpenDate(), entity.getOpenDate())) {
            recordHistory(OrgConstants.HISTORY_OPEN_DATE, entity, operator,
                    dateText(current.getOpenDate()), dateText(entity.getOpenDate()));
        }
    }

    private void recordHistory(String template, OrgDepartmentEntity department, Object... args) {
        historyWriteService.record(department.getId(), String.format(template, args));
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : OaTime.DATE.format(date);
    }

    private static LocalDate openDateOrDefault(String raw) {
        return OaTexts.hasText(raw) ? OrgFactory.openDate(raw) : OaTime.today();
    }

    /** 父节点解析: 空 = 根; 非空须解析合法且不得指向自己或自己的后代 (闸外置 Validator) */
    private Long resolveParent(String rawParentId, Long selfId) {
        Long parentId = OrgIdUtils.parseOrNull(rawParentId);
        departmentValidator.checkParentIdValid(rawParentId, parentId);
        departmentValidator.checkParentNotSelfOrDescendant(parentId, selfId);
        return parentId;
    }
}

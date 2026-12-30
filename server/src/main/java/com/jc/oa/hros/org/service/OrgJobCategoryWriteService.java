package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.JobCategoryAutoAddRequest;
import com.jc.oa.hros.org.dto.JobCategoryAutoAddResult;
import com.jc.oa.hros.org.dto.JobCategoryIdsView;
import com.jc.oa.hros.org.dto.JobCategorySaveRequest;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.OrgSortRequest;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.factory.OrgFactory;
import com.jc.oa.hros.org.mapper.OrgJobCategoryMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位类别写服务: 批量新建 (原站 groups[] 制)、一键生成 (partial 语义)、
 * 整棵子树连带删 (原站无下级拦截)、排序更新。
 * 类别名唯一性原站无观测 (§7.3): 沙箱沿用「类别名不查重」现状 (有意偏离, 无名称唯一索引);
 * 类别编码非空时未删行内唯一 (ORG-1014, 与 V132 部分唯一索引同判据); 换父防环 ORG-1015。
 */
@Service
@RequiredArgsConstructor
public class OrgJobCategoryWriteService {

    private final OrgJobCategoryMapper categoryMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgJobCategoryQueryService queryService;
    private final OrgJobCategoryValidator validator;
    private final OrgFactory factory;

    /**
     * 批量保存: id 空 = 新增, 非空 = 编辑该行 (2026-11-15 契约补全)。
     * 编码非空须未删行内唯一 (ORG-1014); 换父须防环 (ORG-1015)。
     */
    @Transactional
    public JobCategoryIdsView save(JobCategorySaveRequest req) {
        List<Long> ids = new ArrayList<>(req.groups().size());
        for (JobCategorySaveRequest.Group group : req.groups()) {
            Long id = OrgIdUtils.parseOrNull(group.id());
            Long parentId = resolveSup(group.supJobTitleGroupId());
            validator.assertCodeFree(group.code(), id);
            validator.assertNoCycle(id, parentId);
            if (id == null) {
                OrgJobCategoryEntity entity = factory.category(group.title(), parentId);
                entity.setCode(OaTexts.text(OaTexts.trim(group.code())));
                entity.setDescription(OaTexts.blankToNull(OaTexts.trim(group.description())));
                if (group.sort() != null) {
                    entity.setSort(group.sort());
                }
                categoryMapper.insert(entity);
                ids.add(entity.getId());
            } else {
                OrgJobCategoryEntity entity = validator.requireForUpdate(id);
                entity.setName(OaTexts.text(OaTexts.trim(group.title())));
                entity.setParentId(parentId);
                entity.setCode(OaTexts.text(OaTexts.trim(group.code())));
                entity.setDescription(OaTexts.blankToNull(OaTexts.trim(group.description())));
                if (group.sort() != null) {
                    entity.setSort(group.sort());
                }
                categoryMapper.updateById(entity);
                ids.add(id);
            }
        }
        return new JobCategoryIdsView(ids);
    }

    /**
     * 一键生成: 模板逐节点建树, 失败节点进 error 不影响其它分支 (原站 partial 语义);
     * 父节点失败时不展开其 children (子树整体记该父的错, 不重复刷屏)。
     */
    @Transactional
    public JobCategoryAutoAddResult autoAdd(JobCategoryAutoAddRequest req) {
        List<Long> success = new ArrayList<>();
        List<JobCategoryAutoAddResult.AutoAddError> errors = new ArrayList<>();
        for (JobCategoryAutoAddRequest.TemplateNode node : req.template()) {
            createTemplateNode(node, null, success, errors);
        }
        return new JobCategoryAutoAddResult(success, errors);
    }

    /** 删除: 整棵子树连带删; 子树内仍有岗位引用即拒 (ORG-1013) */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgJobCategoryEntity root = OrgErrorCode.CATEGORY_NOT_FOUND.require(
                queryService.findOrNull(id));
        List<Long> ids = subtreeIds(root.getId());
        if (positionMapper.selectCount(Wrappers.<OrgPositionEntity>lambdaQuery()
                .in(OrgPositionEntity::getJobTitleGroupId, ids)) > 0) {
            throw OrgErrorCode.CATEGORY_HAS_POSITION.of();
        }
        categoryMapper.delete(Wrappers.<OrgJobCategoryEntity>lambdaQuery()
                .in(OrgJobCategoryEntity::getId, ids));
    }

    /** 移动排序: 一期只更新 sort 值 */
    @Transactional
    public void updateSort(OrgSortRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        OrgErrorCode.CATEGORY_NOT_FOUND.require(queryService.findOrNull(id));
        OrgJobCategoryEntity patch = new OrgJobCategoryEntity();
        patch.setId(id);
        patch.setSort(req.sort());
        categoryMapper.updateById(patch);
    }

    /** 递归建模板节点 (title 逐节点校验; 成功先入 success 再展开 children) */
    private void createTemplateNode(JobCategoryAutoAddRequest.TemplateNode node, Long parentId,
            List<Long> success, List<JobCategoryAutoAddResult.AutoAddError> errors) {
        String rawTitle = node == null ? null : node.title();
        String title = OaTexts.trim(rawTitle);
        if (!OaTexts.hasText(title)) {
            errors.add(new JobCategoryAutoAddResult.AutoAddError(rawTitle,
                    OrgConstants.JOB_CATEGORY_TITLE_REQUIRED));
            return;
        }
        if (title.length() > OrgConstants.JOB_CATEGORY_TITLE_MAX_LEN) {
            errors.add(new JobCategoryAutoAddResult.AutoAddError(rawTitle,
                    OrgConstants.JOB_CATEGORY_TITLE_TOO_LONG));
            return;
        }
        OrgJobCategoryEntity entity = factory.category(title, parentId);
        categoryMapper.insert(entity);
        success.add(entity.getId());
        if (node.children() == null) {
            return;
        }
        for (JobCategoryAutoAddRequest.TemplateNode child : node.children()) {
            createTemplateNode(child, entity.getId(), success, errors);
        }
    }

    /** 子树 id 集 (含自身; 环数据靠 seen 去重不死循环) */
    private List<Long> subtreeIds(Long rootId) {
        List<OrgJobCategoryEntity> all = queryService.allSorted();
        List<Long> ids = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ids.add(rootId);
        seen.add(rootId);
        for (int cursor = 0; cursor < ids.size(); cursor++) {
            Long parentId = ids.get(cursor);
            for (OrgJobCategoryEntity row : all) {
                if (parentId.equals(row.getParentId()) && seen.add(row.getId())) {
                    ids.add(row.getId());
                }
            }
        }
        return ids;
    }

    /** 上级解析: 空 = 根; 非数字/查无同折 ORG-1011 (批量新建无换父, 环校验不适用) */
    private Long resolveSup(String rawSupId) {
        Long supId = OrgIdUtils.parseOrNull(rawSupId);
        if (supId == null && OaTexts.hasText(OaTexts.trim(rawSupId))) {
            throw OrgErrorCode.CATEGORY_NOT_FOUND.of();
        }
        if (supId != null) {
            OrgErrorCode.CATEGORY_NOT_FOUND.require(queryService.findOrNull(supId));
        }
        return supId;
    }
}

package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.entity.OrgJobCategoryEntity;
import com.jc.oa.hros.org.mapper.OrgJobCategoryMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 岗位类别写规则闸 (红线 I 节 24: 多行规则判断外置): 编辑目标存在性 / 编码唯一 / 换父防环。
 * 错误出口全走 OrgErrorCode。
 */
@Component
@RequiredArgsConstructor
public class OrgJobCategoryValidator {

    private final OrgJobCategoryMapper categoryMapper;
    private final OrgJobCategoryQueryService queryService;

    /** 编辑目标存在性 (id 非空才查; 查无 ORG-1011) */
    public OrgJobCategoryEntity requireForUpdate(Long id) {
        return OrgErrorCode.CATEGORY_NOT_FOUND.require(queryService.findOrNull(id));
    }

    /** 编码未删行内唯一 (ORG-1014): 空编码不占位 (V132 只在非空上建部分唯一索引) */
    public void assertCodeFree(String rawCode, Long selfId) {
        String code = OaTexts.trim(rawCode);
        if (!OaTexts.hasText(code)) {
            return;
        }
        boolean taken = categoryMapper.selectCount(Wrappers.<OrgJobCategoryEntity>lambdaQuery()
                .eq(OrgJobCategoryEntity::getCode, code)
                .ne(selfId != null, OrgJobCategoryEntity::getId, selfId)) > 0;
        if (taken) {
            throw OrgErrorCode.CATEGORY_CODE_EXISTS.of(code);
        }
    }

    /** 换父防环 (ORG-1015): 新父不能是自己或自己的后代 */
    public void assertNoCycle(Long selfId, Long parentId) {
        if (selfId == null || parentId == null) {
            return;
        }
        if (subtreeIds(selfId).contains(parentId)) {
            throw OrgErrorCode.CATEGORY_PARENT_INVALID.of();
        }
    }

    /** 子树 id 集 (含自身; 环数据靠 seen 去重不死循环) */
    private Set<Long> subtreeIds(Long rootId) {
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
        return seen;
    }
}

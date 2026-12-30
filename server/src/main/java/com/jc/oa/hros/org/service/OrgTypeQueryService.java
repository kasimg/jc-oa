package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.dto.OrgTypeView;
import com.jc.oa.hros.org.entity.OrgTypeEntity;
import com.jc.oa.hros.org.mapper.OrgTypeMapper;
import com.jc.oa.hros.org.mapping.OrgMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 组织类型字典读服务 (只读 —— 翻案依据 org.md §7.2, 无写侧服务)。 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgTypeQueryService {

    private final OrgTypeMapper orgTypeMapper;

    /** GET /api/org/org-types 行集 (sort 升序) */
    public List<OrgTypeView> list() {
        return allSorted().stream().map(OrgMapping::orgTypeView).toList();
    }

    /**
     * type_key → 类型名 映射 (部门行 categoryName 拼列 + 写侧类型合法性守卫共用)。
     * 包内私有: 红线① 公开 service 方法禁 Map 出参 (新增零冻结), 同包消费不受影响。
     */
    Map<Integer, String> nameByKey() {
        Map<Integer, String> out = new LinkedHashMap<>();
        for (OrgTypeEntity t : allSorted()) {
            out.put(t.getTypeKey(), OaTexts.text(t.getName()));
        }
        return out;
    }

    /** 类型键是否存在于字典 (写侧校验; 禁注入别域数据, 本域单表查) */
    public boolean existsKey(Integer typeKey) {
        if (typeKey == null) {
            return false;
        }
        return orgTypeMapper.selectCount(Wrappers.<OrgTypeEntity>lambdaQuery()
                .eq(OrgTypeEntity::getTypeKey, typeKey)) > 0;
    }

    public List<OrgTypeEntity> allSorted() {
        return orgTypeMapper.selectList(Wrappers.<OrgTypeEntity>lambdaQuery()
                .orderByAsc(OrgTypeEntity::getSort)
                .orderByAsc(OrgTypeEntity::getId));
    }
}

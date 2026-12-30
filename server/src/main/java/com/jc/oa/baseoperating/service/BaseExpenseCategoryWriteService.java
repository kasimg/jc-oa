package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.dto.BaseExpenseCategoryView;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingExpenseFactory;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper.CategoryRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.system.config.service.SysDictMirrorWriteService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地支出分类字典写服务（维护分类并同步审批控件镜像字典，已引用分类只停用不物理删除）。
 */
@Service
@RequiredArgsConstructor
public class BaseExpenseCategoryWriteService {

    private final BaseExpenseCategoryMapper categoryMapper;
    private final BaseExpenseCategoryValidator validator;
    private final BaseOperatingExpenseFactory factory;
    private final SysDictMirrorWriteService dictMirrorWriteService;

    @Transactional
    public BaseExpenseCategoryView save(Long id, String rawName, Integer sortNum) {
        String name = validator.requireValidName(rawName, id);
        int sort = sortNum == null ? 90 : sortNum;
        BaseExpenseCategoryEntity entity;
        if (id == null) {
            entity = factory.category(name, sort);
            categoryMapper.insert(entity);
        } else {
            entity = validator.requireById(id);
            entity.setName(name);
            entity.setSortNum(sort);
            categoryMapper.updateById(entity);
        }
        syncDictMirror();
        return toView(entity);
    }

    @Transactional
    public BaseExpenseCategoryView toggle(long id, boolean enabled) {
        BaseExpenseCategoryEntity entity = validator.requireById(id);
        entity.setEnabled(enabled);
        categoryMapper.updateById(entity);
        syncDictMirror();
        return toView(entity);
    }

    @Transactional
    public void delete(long id) {
        BaseExpenseCategoryEntity entity = validator.requireById(id);
        validator.requireDeletable(entity);
        categoryMapper.deleteById(id);
        syncDictMirror();
    }

    private void syncDictMirror() {
        List<String> enabledNames = categoryMapper.listAllRows().stream()
                .filter(row -> !Boolean.FALSE.equals(row.enabled()))
                .map(CategoryRow::name)
                .toList();
        dictMirrorWriteService.syncBaseExpenseCategories(enabledNames);
    }

    private BaseExpenseCategoryView toView(BaseExpenseCategoryEntity entity) {
        CategoryRow row = new CategoryRow(
                entity.getId(), entity.getName(), entity.getSortNum(),
                entity.getEnabled(), entity.getPreset());
        return BaseOperatingExpenseMapping.categoryView(row, validator.isReferenced(entity));
    }
}

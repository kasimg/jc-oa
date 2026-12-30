package com.jc.oa.system.config.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典只读镜像同步窄门面（供 baseoperating 同步基地支出分类启用项到 sys_dict_data，
 * 使审批引擎 dictPick 控件与前端 DICT_ROWS 实时同源；登记 DomainFacadeTest.FACADE_ALLOWLIST）。
 */
@Service
@RequiredArgsConstructor
public class SysDictMirrorWriteService {

    private static final String BASE_EXPENSE_CATEGORY_TYPE = "base_expense_category";

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;

    /** 同步基地支出分类启用项到 sys_dict_data（仅限 base_expense_category 类型） */
    @Transactional
    public void syncBaseExpenseCategories(List<String> enabledNames) {
        SysDictTypeEntity type = typeMapper.selectOne(Wrappers.<SysDictTypeEntity>lambdaQuery()
                .eq(SysDictTypeEntity::getDictType, BASE_EXPENSE_CATEGORY_TYPE)
                .last("limit 1"));
        if (type == null) {
            SysDictTypeEntity created = new SysDictTypeEntity();
            created.setDictName("基地支出分类");
            created.setDictType(BASE_EXPENSE_CATEGORY_TYPE);
            created.setStatus(DictService.STATUS_ENABLED);
            created.setRemark("基地支出分类字典镜像（由 base_expense_category 同步，不含自营工资）");
            typeMapper.insert(created);
        }
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, BASE_EXPENSE_CATEGORY_TYPE));
        int sort = DictService.SORT_STEP;
        for (String name : enabledNames) {
            SysDictDataEntity row = new SysDictDataEntity();
            row.setDictType(BASE_EXPENSE_CATEGORY_TYPE);
            row.setDictLabel(name);
            row.setDictValue(name);
            row.setDictSort(sort);
            row.setStatus(DictService.STATUS_ENABLED);
            row.setIsDefault(Boolean.FALSE);
            dataMapper.insert(row);
            sort += DictService.SORT_STEP;
        }
    }
}

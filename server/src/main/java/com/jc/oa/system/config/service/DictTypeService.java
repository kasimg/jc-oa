package com.jc.oa.system.config.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.config.dto.DictTypeView;
import com.jc.oa.system.config.dto.DictView;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;

/**
 * 字典类型轨 (CT1② 自 DictService 顶格拆出): 新建类型 + 改名 + bootstrap dictTypes 目录。
 * 条目值的覆写/标识仍在 {@link DictService}, 两轨共用 sys_dict_type 表但动作不交叠。
 * 规则闸外置 {@link DictTypeValidator} (红线 I 节 24)。
 */
@Service
@RequiredArgsConstructor
public class DictTypeService {

    private final SysDictTypeMapper typeMapper;

    private final DictTypeValidator typeValidator;

    /** 新建字典类型 (CT1②): 编码字母开头+查重, tag_ 前缀保留给标签轨; 挂现成 dict 写点不新增种子 */
    @Transactional
    public DictView createType(String dictName, String dictType) {
        String name = OaTexts.trim(dictName);
        String code = typeValidator.checkCreate(dictType);
        SysDictTypeEntity row = new SysDictTypeEntity();
        row.setDictName(name);
        row.setDictType(code);
        row.setStatus(0);
        typeMapper.insert(row);
        return new DictView(code, name, List.of(), List.of());
    }

    /** 字典类型改名 (2026-11-12): 只改 dict_name 显示名, 编码冻结 —— 字典项/审批控件绑定/业务单据
     *  一律引 dict_type, 改编码等于级联。tag_ 前缀拒 (名称即标签分类的业务键, 见 TagService.requireTagType);
     *  名称不查重 (与 createType 同口径, dict_name 本无唯一约束, 重名不影响按编码引用的任何逻辑) */
    @Transactional
    public DictTypeView renameType(String dictType, String dictName) {
        String name = OaTexts.trim(dictName);
        SysDictTypeEntity row = typeValidator.requireRenamable(dictType);
        SysDictTypeEntity upd = new SysDictTypeEntity();
        upd.setId(row.getId());
        upd.setDictName(name);
        typeMapper.updateById(upd);
        return new DictTypeView(row.getDictType(), name);
    }

    /** bootstrap 顶层键 dictTypes (CT1): 全部非标签/打款公司类型, 前端给 DICT_ROWS 补新建类型行 */
    public List<DictTypeView> typeCatalog() {
        List<DictTypeView> out = new ArrayList<>();
        for (SysDictTypeEntity t : typeMapper.selectList(Wrappers.<SysDictTypeEntity>lambdaQuery()
                .orderByAsc(SysDictTypeEntity::getId))) {
            if (t.getDictType().startsWith(DictService.TAG_PREFIX)
                    || DictService.PAYER_CODE.equals(t.getDictType())
                    || DictService.PAYER_LEGACY_CODE.equals(t.getDictType())) {
                continue;
            }
            out.add(new DictTypeView(t.getDictType(), t.getDictName()));
        }
        return out;
    }
}

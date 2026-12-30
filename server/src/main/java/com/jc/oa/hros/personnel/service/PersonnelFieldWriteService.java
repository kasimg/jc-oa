package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelHeaderTexts;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldKeyRequest;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldUpdateRequest;
import com.jc.oa.hros.personnel.dto.PersonnelFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldValueEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpListHeaderEntity;
import com.jc.oa.hros.personnel.enums.CustomFieldTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldValueMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpListHeaderMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFieldMapping;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.HeaderDef;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字段层写服务: 自定义字段增改删 (键服务端生成 field_ + 6 位数字, 按 field_key 定位)
 * 与花名册列头保存 (固定 6 列恒在最前, 其余按提交顺序)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelFieldWriteService {

    private static final Pattern CUSTOM_KEY = Pattern.compile(PersonnelFieldConstants.CUSTOM_KEY_REGEX);
    private static final int KEY_ATTEMPTS = 100;

    private final PersonnelEmpFieldMapper fieldMapper;
    private final PersonnelEmpFieldValueMapper valueMapper;
    private final PersonnelEmpListHeaderMapper headerMapper;
    private final PersonnelFieldQueryService queryService;

    /** 新建自定义字段 (返回含服务端生成键的字段对象) */
    @Transactional
    public PersonnelFieldView create(PersonnelCustomFieldSaveRequest req) {
        assertGroupAndType(req.fieldGroup(), req.fieldType());
        PersonnelEmpFieldEntity e = new PersonnelEmpFieldEntity();
        e.setFieldKey(nextFieldKey());
        e.setFieldName(requireName(req.fieldName()));
        e.setFieldGroup(req.fieldGroup());
        e.setFieldType(req.fieldType());
        e.setFieldReference(reference(req.fieldReference()));
        e.setIsRequired(Boolean.TRUE.equals(req.isRequired()));
        e.setIsUsed(true);
        e.setMaxLength(maxLength(req.maxLength()));
        e.setFieldOrder(PersonnelFieldConstants.FIELD_ORDER_DEFAULT);
        fieldMapper.insert(e);
        return PersonnelFieldMapping.customView(
                PersonnelErrorCode.FIELD_NOT_FOUND.require(fieldMapper.selectById(e.getId())));
    }

    /** 更新自定义字段 (field_key 定位; 不改启用态) */
    @Transactional
    public PersonnelFieldView update(PersonnelCustomFieldUpdateRequest req) {
        PersonnelEmpFieldEntity e = requireField(req.fieldKey());
        assertGroupAndType(req.fieldGroup(), req.fieldType());
        e.setFieldName(requireName(req.fieldName()));
        e.setFieldGroup(req.fieldGroup());
        e.setFieldType(req.fieldType());
        e.setFieldReference(reference(req.fieldReference()));
        e.setIsRequired(Boolean.TRUE.equals(req.isRequired()));
        e.setMaxLength(maxLength(req.maxLength()));
        fieldMapper.updateById(e);
        return PersonnelFieldMapping.customView(e);
    }

    /** 删除自定义字段 (逻辑删定义, 连带逻辑删全部员工值) */
    @Transactional
    public void delete(PersonnelCustomFieldKeyRequest req) {
        PersonnelEmpFieldEntity e = requireField(req.fieldKey());
        fieldMapper.deleteById(e.getId());
        valueMapper.delete(Wrappers.<PersonnelEmpFieldValueEntity>lambdaQuery()
                .eq(PersonnelEmpFieldValueEntity::getFieldKey, e.getFieldKey()));
    }

    /** 保存列头: 固定列恒在最前, fields 顺序即列顺序, hideFields 里的非固定列被剔除 */
    @Transactional
    public PersonnelListHeaderView saveHeader(PersonnelListHeaderSaveRequest req) {
        queryService.requireAction(req.action());
        Set<String> known = knownKeys();
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (HeaderDef def : PersonnelFieldCatalog.fixedFields()) {
            if (PersonnelFieldConstants.PINNED_HEADER_KEYS.contains(def.key())) {
                selected.add(def.key());
            }
        }
        if (req.fields() != null) {
            for (PersonnelListHeaderFieldView field : req.fields()) {
                addKey(selected, known, field == null ? null : field.fieldKey());
            }
        }
        if (req.hideFields() != null) {
            for (String key : req.hideFields()) {
                if (OaTexts.hasText(key) && !isFixed(key)) {
                    selected.remove(key);
                }
            }
        }
        String joined = String.join(PersonnelHeaderTexts.SELECTED_SEP, selected);
        PersonnelEmpListHeaderEntity row = headerMapper.selectById(req.action());
        if (row == null) {
            row = new PersonnelEmpListHeaderEntity();
            row.setAction(req.action());
            row.setSelectedKeys(joined);
            row.setUpdatedAt(OaTime.now());
            headerMapper.insert(row);
        } else {
            row.setSelectedKeys(joined);
            row.setUpdatedAt(OaTime.now());
            headerMapper.updateById(row);
        }
        return queryService.header(req.action());
    }

    /** field_key 形状 + 存在性闸 */
    private PersonnelEmpFieldEntity requireField(String fieldKey) {
        String key = OaTexts.trim(fieldKey);
        if (!CUSTOM_KEY.matcher(key).matches()) {
            throw PersonnelErrorCode.FIELD_KEY_INVALID.of();
        }
        return PersonnelErrorCode.FIELD_NOT_FOUND.require(queryService.findCustomOrNull(key));
    }

    /** 组/控件类型闸 (组只收 10/20/30, 类型只收 1/2/3/4/5/7) */
    private void assertGroupAndType(Integer group, Integer type) {
        if (group == null || !PersonnelFieldConstants.CUSTOM_GROUPS.contains(group)
                || !CustomFieldTypeEnum.valid(type)) {
            throw PersonnelErrorCode.FIELD_TYPE_INVALID.of();
        }
    }

    /** 字段名闸 (过 bean validation 后仍防直调服务传空白) */
    private String requireName(String raw) {
        String name = OaTexts.blankToNull(raw);
        if (name == null) {
            throw PersonnelErrorCode.FIELD_NAME_REQUIRED.of();
        }
        return name;
    }

    /** 选项串归一 (空白出 null) */
    private String reference(String raw) {
        String value = OaTexts.blankToNull(raw);
        return value == null ? null : value.substring(0, Math.min(value.length(),
                PersonnelFieldConstants.FIELD_REFERENCE_MAX));
    }

    /** 值长度归一 (1..100) */
    private int maxLength(Integer raw) {
        int value = raw == null ? PersonnelFieldConstants.FIELD_MAX_LENGTH : raw;
        return Math.min(Math.max(value, 1), PersonnelFieldConstants.FIELD_MAX_LENGTH);
    }

    /** 服务端生成未占用的 field_ + 6 位数字 */
    private String nextFieldKey() {
        for (int i = 0; i < KEY_ATTEMPTS; i++) {
            String key = String.format(PersonnelFieldConstants.CUSTOM_KEY_FORMAT,
                    ThreadLocalRandom.current().nextInt(PersonnelFieldConstants.CUSTOM_KEY_MOD));
            if (!fieldKeyExists(key)) {
                return key;
            }
        }
        throw PersonnelErrorCode.FIELD_KEY_EXHAUSTED.of();
    }

    private boolean fieldKeyExists(String key) {
        return fieldMapper.selectCount(Wrappers.<PersonnelEmpFieldEntity>lambdaQuery()
                .eq(PersonnelEmpFieldEntity::getFieldKey, key)) > 0;
    }

    /** 合法列键集合 = 固定列 + 62 系统列 + 8 默认附加列 + 启用自定义字段 */
    private Set<String> knownKeys() {
        Set<String> out = new LinkedHashSet<>(PersonnelFieldCatalog.headerKeys());
        for (PersonnelEmpFieldEntity custom : queryService.customFields()) {
            out.add(custom.getFieldKey());
        }
        return out;
    }

    private void addKey(Set<String> selected, Set<String> known, String rawKey) {
        if (!OaTexts.hasText(rawKey)) {
            return;
        }
        String key = OaTexts.trim(rawKey);
        if (!known.contains(key)) {
            throw PersonnelErrorCode.HEADER_FIELD_INVALID.of(key);
        }
        selected.add(key);
    }

    private boolean isFixed(String key) {
        return PersonnelFieldConstants.PINNED_HEADER_KEYS.contains(key);
    }
}

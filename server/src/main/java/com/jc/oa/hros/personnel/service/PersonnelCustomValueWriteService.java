package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelUpdateTexts;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldValueEntity;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldValueMapper;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工自定义字段值写服务: 原站把 field_* 当全量编辑顶层动态键收下但不回读 (探测 120/128),
 * 本仓按「员工 × 字段」值表落库 —— 空值 = 删值行, 值最长按定义侧 max_length 闸。
 * 非 field_ 前缀的键一律忽略 (派生键/单据键不进值表)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelCustomValueWriteService {

    private final PersonnelEmpFieldMapper fieldMapper;
    private final PersonnelEmpFieldValueMapper valueMapper;
    private final PersonnelFactory factory;

    /** 逐个 field_* 动态键落值 (字段未登记 = PER-1062) */
    @Transactional
    public void save(Long employeeId, Map<String, Object> body) {
        for (Map.Entry<String, Object> entry : body.entrySet()) {
            if (entry.getKey().matches(PersonnelFieldConstants.CUSTOM_KEY_REGEX)) {
                saveOne(employeeId, entry.getKey(), entry.getValue());
            }
        }
    }

    private void saveOne(Long employeeId, String fieldKey, Object raw) {
        PersonnelEmpFieldEntity def = PersonnelErrorCode.FIELD_NOT_FOUND.require(
                fieldMapper.selectOne(Wrappers.<PersonnelEmpFieldEntity>lambdaQuery()
                        .eq(PersonnelEmpFieldEntity::getFieldKey, fieldKey)));
        String value = textValue(def, raw);
        PersonnelEmpFieldValueEntity row = valueMapper.selectOne(
                Wrappers.<PersonnelEmpFieldValueEntity>lambdaQuery()
                        .eq(PersonnelEmpFieldValueEntity::getEmployeeId, employeeId)
                        .eq(PersonnelEmpFieldValueEntity::getFieldKey, fieldKey));
        if (value == null) {
            if (row != null) {
                valueMapper.deleteById(row.getId());
            }
            return;
        }
        if (row == null) {
            valueMapper.insert(factory.customValue(employeeId, fieldKey, value));
            return;
        }
        row.setFieldValue(value);
        valueMapper.updateById(row);
    }

    /** 值归一 (多选集合拼逗号) + 长度闸; 空值 → null (删行) */
    private String textValue(PersonnelEmpFieldEntity def, Object raw) {
        String value = raw instanceof Collection<?> items ? join(items)
                : OaTexts.blankToNull(OaTexts.text(raw));
        if (!OaTexts.hasText(value)) {
            return null;
        }
        int maxLength = def.getMaxLength() == null
                ? PersonnelFieldConstants.FIELD_MAX_LENGTH : def.getMaxLength();
        if (value.length() > maxLength) {
            throw PersonnelErrorCode.CUSTOM_VALUE_TOO_LONG.of(def.getFieldName(), maxLength);
        }
        return value;
    }

    private String join(Collection<?> items) {
        return items.stream().map(OaTexts::text)
                .collect(Collectors.joining(PersonnelUpdateTexts.CUSTOM_VALUE_SEP));
    }
}

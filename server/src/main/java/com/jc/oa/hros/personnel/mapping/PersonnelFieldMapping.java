package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.dto.PersonnelFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelHeaderOptionView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderFieldView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.FieldDef;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.HeaderDef;

/**
 * 字段层读映射单源 (纯函数 catalog/entity → view): 系统字段元数据、自定义字段、列头对象。
 * 列宽/停靠/提示按原站基线 (头像 40、姓名 100、试用期 100、离职类型 80, 其余 140)。
 */
public final class PersonnelFieldMapping {

    private PersonnelFieldMapping() {
    }

    /** 系统字段定义 → 字段视图 (组 0 为展示字段, 不可编辑) */
    public static PersonnelFieldView fieldView(FieldDef def) {
        boolean editable = def.group() != PersonnelFieldTexts.DISPLAY_GROUP;
        return new PersonnelFieldView(def.key(), def.name(), def.group(), def.fieldType(),
                PersonnelFieldTexts.EMPTY_TEXT, false, editable, true, true,
                PersonnelFieldConstants.FIELD_MAX_LENGTH, 0);
    }

    /** 自定义字段实体 → 字段视图 */
    public static PersonnelFieldView customView(PersonnelEmpFieldEntity e) {
        return new PersonnelFieldView(e.getFieldKey(), OaTexts.text(e.getFieldName()),
                e.getFieldGroup(), e.getFieldType(), OaTexts.text(e.getFieldReference()),
                Boolean.TRUE.equals(e.getIsRequired()), true, false,
                Boolean.TRUE.equals(e.getIsUsed()), maxLength(e), order(e));
    }

    /** 系统列头定义 → 列头对象 */
    public static PersonnelListHeaderFieldView headerView(HeaderDef def) {
        return new PersonnelListHeaderFieldView(def.key(), def.name(), def.fieldType(),
                def.businessType(), def.group(), true, def.fixed(), option(def));
    }

    /** 自定义字段实体 → 列头对象 (业务类型恒 text, 默认宽 140) */
    public static PersonnelListHeaderFieldView customHeaderView(PersonnelEmpFieldEntity e) {
        PersonnelHeaderOptionView option = new PersonnelHeaderOptionView(
                PersonnelFieldConstants.HEADER_DEFAULT_WIDTH, PersonnelFieldConstants.FIXED_NONE,
                false, PersonnelFieldConstants.WIDTH_TYPE_NONE);
        return new PersonnelListHeaderFieldView(e.getFieldKey(), OaTexts.text(e.getFieldName()),
                e.getFieldType(), PersonnelFieldConstants.BUSINESS_TEXT, e.getFieldGroup(),
                false, false, option);
    }

    private static PersonnelHeaderOptionView option(HeaderDef def) {
        boolean docked = PersonnelFieldConstants.FIXED_LEFT.equals(def.dock());
        String dock = docked ? PersonnelFieldConstants.FIXED_LEFT : PersonnelFieldConstants.FIXED_NONE;
        String widthType = docked ? PersonnelFieldConstants.WIDTH_TYPE_FIXED
                : PersonnelFieldConstants.WIDTH_TYPE_NONE;
        return new PersonnelHeaderOptionView(def.width(), dock, def.tooltip(), widthType);
    }

    private static int maxLength(PersonnelEmpFieldEntity e) {
        return e.getMaxLength() == null ? PersonnelFieldConstants.FIELD_MAX_LENGTH : e.getMaxLength();
    }

    private static int order(PersonnelEmpFieldEntity e) {
        return e.getFieldOrder() == null ? PersonnelFieldConstants.FIELD_ORDER_DEFAULT : e.getFieldOrder();
    }
}

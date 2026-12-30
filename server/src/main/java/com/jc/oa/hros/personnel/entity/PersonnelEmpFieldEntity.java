package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 自定义字段定义 (V136 hros_emp_field; 原站 emp_field 的服务端生成键 field_ + 6 位数字)。 */
@Getter
@Setter
@TableName("hros_emp_field")
public class PersonnelEmpFieldEntity extends BaseEntity {

    /** 字段键 (field_ + 6 位数字, 未删行内唯一) */
    private String fieldKey;

    /** 字段名称 */
    private String fieldName;

    /** 所属编辑组 (10 在职 / 20 基本 / 30 联系) */
    private Integer fieldGroup;

    /** 控件类型 (CustomFieldTypeEnum: 1/2/3/4/5/7) */
    private Integer fieldType;

    /** 选项串 (逗号分隔, 单选/多选使用) */
    private String fieldReference;

    /** 是否必填 */
    private Boolean isRequired;

    /** 是否启用 */
    private Boolean isUsed;

    /** 值最大长度 */
    private Integer maxLength;

    /** 排序 (新字段缺省 999) */
    private Integer fieldOrder;
}

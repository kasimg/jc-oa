package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 组织类型字典行 (V125 hros_org_type) —— 13 预置类只读字典。
 * 〔翻案依据 org.md §7.2〕原站租户侧启停写口 POST/PUT 全 405 不可观测,
 * 复刻对齐做只读字典, 「租户内可启停」原推断作废; is_used 列保留但无写口 (恒真)。
 */
@Getter
@Setter
@TableName("hros_org_type")
public class OrgTypeEntity extends BaseEntity {

    /** 原站键值 (公司 1 / 部门 2 / … / 办公室 14, 10 缺位照原样) */
    private Integer typeKey;

    /** 类型名 (category 词面, 留痕与回显用) */
    private String name;

    /** 展示序 */
    private Integer sort;

    /** 建节点缺省类型 (部门) */
    private Boolean isDefault;

    /** 启停位 (只读字典, 沙箱无写口) */
    private Boolean isUsed;
}

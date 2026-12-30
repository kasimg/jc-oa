package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 岗位类别树 (V100 hros_job_category) —— 岗位的分组维度, 与部门树独立。
 */
@Getter
@Setter
@TableName("hros_job_category")
public class OrgJobCategoryEntity extends BaseEntity {

    /** 上级类别 id (NULL = 根节点) */
    private Long parentId;

    /** 类别名称 */
    private String name;

    /** 类别编码 (未删行内全局唯一) */
    private String code;

    /** 类别描述 */
    private String description;

    /** 同级排序 */
    private Integer sort;
}

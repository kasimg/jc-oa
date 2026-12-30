package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 岗位汇报关系边 (V133 hros_position_relation)。
 * 一行 = 子岗 (jobTitleId) 汇报给父岗 (parentJobTitleId); 读父子两向都查本表,
 * 因此「从子岗设父 / 从父岗设子」天然双向一致, 不落两份真值。
 */
@Getter
@Setter
@TableName("hros_position_relation")
public class OrgPositionRelationEntity extends BaseEntity {

    /** 子岗 id (汇报方) */
    private Long jobTitleId;

    /** 父岗 id (被汇报方) */
    private Long parentJobTitleId;
}

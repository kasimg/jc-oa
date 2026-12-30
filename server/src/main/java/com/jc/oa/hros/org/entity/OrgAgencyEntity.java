package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 架构图管理机构节点 (V134 hros_org_agency) —— 原站 org_chart/agency, 挂公司根下。
 * 出参 type 恒 4 (服务端置值, 不落列); 副职 deputy 本轮无写口, 读口恒空数组。
 */
@Getter
@Setter
@TableName("hros_org_agency")
public class OrgAgencyEntity extends BaseEntity {

    /** 管理机构名称 */
    private String name;

    /** 负责人员工 id (本轮无写口, 保留结构位) */
    private Long leaderEmpId;

    /** 负责人姓名快照 */
    private String leaderName;

    /** 同层排序 (缺省 0) */
    private Integer sort;
}

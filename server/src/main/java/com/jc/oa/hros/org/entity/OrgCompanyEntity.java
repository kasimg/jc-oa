package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司根信息单例 (V134 hros_org_company) —— 原站 org_chart/detail 根节点与 stat_info 的数据源。
 * 固定主键 id=1 且全租户唯一: 单例表无删除语义, 故不继承 BaseEntity (无 identity / 审计 / 逻辑删),
 * 无行时读口按「公司」兜底 (见 OrgChartQueryService 注释)。
 */
@Getter
@Setter
@TableName("hros_org_company")
public class OrgCompanyEntity {

    /** 单例主键, 恒为 1 (外部输入, 非自增) */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 公司名称 (无行时读口回「公司」) */
    private String name;

    /** 公司负责人员工 id (可空) */
    private Long leaderEmpId;

    /** 公司负责人姓名快照 */
    private String leaderName;

    /** 公司负责人岗位职务快照 (写入口时由员工岗位回读) */
    private String leaderJobTitle;

    /** 架构图是否展示组织 (本轮只读) */
    private Boolean showOrganization;

    /** 最近一次更新时间 (单例表轻量审计列) */
    private LocalDateTime updatedAt;
}

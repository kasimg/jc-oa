package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 部门/组织树 (V100 hros_department, V125 升级全形态列)。
 * 真名列对齐 org.md §7.1: code→serial_no (组织编码全租户唯一)、category (组织类型键)、
 * status 反向编号 2=启用 (OrgDepartmentStatusEnum, 与岗位侧体系相反)。
 * 负责人一期文本列保留为快照回显, emp_id 引用列照台账 §1 判据接线 (选人写口在 leader/update)。
 */
@Getter
@Setter
@TableName("hros_department")
public class OrgDepartmentEntity extends BaseEntity {

    /** 上级部门 id (NULL = 根节点) */
    private Long parentId;

    /** 部门名称 */
    private String name;

    /** 组织编码 serial_no (未删行内全局唯一; 可空 = 建档未填, 原站 add 必填仅 name) */
    private String serialNo;

    /** 组织类型键 (hros_org_type.type_key; 类型混合挂树无层级约束照实测 §7.1 seq=35) */
    private Integer category;

    /** 状态 (OrgDepartmentStatusEnum: 2 启用 / 1 已停用; 停用 = 进历史组织回收站) */
    private Integer status;

    /** 启用日期 (原站 add 缺省落租户账期日不可观测, 沙箱落操作当日属规格裁量) */
    private LocalDate openDate;

    /** 停用日期 (close 必填, §7.1) */
    private LocalDate closeDate;

    /** 停用原因 (非必填, 可存空串 —— §7.1 翻案: 原稿「必填停用原因」有误, 只有日期必填) */
    private String closeReason;

    /** 组织简称 (2~15 字) */
    private String shortName;

    /** 组织职能 (§7.1 行对象 ability) */
    private String ability;

    /** 组织描述 (V100 存量列, 原站行对象同名 description) */
    private String description;

    /** 备注 */
    private String remark;

    /** 是否虚拟组织 */
    private Boolean isVirtual;

    /** 组织负责人姓名 (快照回显列) */
    private String leaderName;

    /** 分管领导姓名 (快照回显列) */
    private String branchLeaderName;

    /** 组织负责人员工 id (可空; leader/update 写口维护, 物理删预校验「兼任」拦依据) */
    private Long leaderEmpId;

    /** 分管领导员工 id (可空) */
    private Long branchLeaderEmpId;

    /** 同级排序 (升序渲染, 同值按 id; reorder 显式序号制照 §7.1) */
    private Integer sort;
}

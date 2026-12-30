package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作区域 (V130 hros_work_area) —— parent_id 组树的 1~3 级字典 (§7.7)。
 * 空树时读口现造 unknown_group 虚拟根, 虚拟节点不入库。
 */
@Getter
@Setter
@TableName("hros_work_area")
public class OrgWorkAreaEntity extends BaseEntity {

    /** 上级区域 id (空 = 根, 层级 1) */
    private Long parentId;

    /** 区域名称 */
    private String name;

    /** 层级 1..3 (第 4 级原站 10208 拦) */
    private Integer level;

    /** 同级排序 */
    private Integer sort;
}

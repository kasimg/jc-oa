package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/**
 * 数据范围勾选明细 (V135 hros_data_scope_object) —— 四类对象共用, 按 scope_type 分区。
 * 整类覆盖保存 = 先物理清该类旧行再插新行 (配置表无逻辑删语义, 不继承 BaseEntity)。
 */
@Getter
@Setter
@TableName("hros_data_scope_object")
public class OrgDataScopeObjectEntity {

    /** 自增主键 (覆盖保存时整类物理替换, id 仅作行标识) */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 范围类型 (OrgScopeTypeEnum.code) */
    private String scopeType;

    /** 对象 id (dept/work_area 为各自表主键; 另两类沙箱无实体源, 不落明细) */
    private Long objectId;
}

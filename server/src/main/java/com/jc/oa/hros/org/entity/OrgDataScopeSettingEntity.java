package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/**
 * 数据范围全选开关 (V135 hros_data_scope_setting) —— 四类对象各一行, 主键是范围类型。
 * 配置表无审计列 / 逻辑删语义, 故不继承 BaseEntity; 缺行时读口按「全选」兜底。
 */
@Getter
@Setter
@TableName("hros_data_scope_setting")
public class OrgDataScopeSettingEntity {

    /** 范围类型 (OrgScopeTypeEnum.code: dept / work_area / contract_company / business_line) */
    @TableId(type = IdType.INPUT)
    private String scopeType;

    /** 是否全选 (true = 该类全部对象勾选, 明细表清空) */
    private Boolean selectAll;
}

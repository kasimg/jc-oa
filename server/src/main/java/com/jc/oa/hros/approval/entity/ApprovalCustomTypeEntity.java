package com.jc.oa.hros.approval.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 审批流程模板 (V170 建为自定义类型, 控件化刀1 语义升级为统一模板载体): 每行 = 一个
 * 流程模板 —— 19 组件预设行 (preset, form_type = 内置码) + 用户自建行 (form_type 2000+
 * 服务端发号, 含软删行占位不复用)。停用 = 设计器展示态 (发起闸不吃 preset 行); 发起停发
 * 由 apply_hidden 独立承载 (与 enabled 语义两轴)。删除守卫 = 该型已有审批单拒删 (APR-1096)
 * + 预设行不可删 (APR-1101)。
 */
@Getter
@Setter
@TableName("hros_approval_custom_type")
public class ApprovalCustomTypeEntity extends BaseEntity {

    /** 对外即 hros_approval_form.form_type (用户行 2000+ 服务端发号; 预设行 = 内置码) */
    private Integer formType;

    /** 模板名 (发起下拉/列表类型列; formTypeText 动态源) */
    private String name;

    /** 备注 */
    private String remark;

    /** 停用 (预设行 = 设计器展示态, 不接发起闸; 用户行 = 不可再发起) */
    private Boolean enabled;

    /** 表单通用控件清单 (V172 ext JSONB {"controls":[...],"meta":{...}}; 事由/附件恒有不进池,
     *  表单形状挂类型不挂模板 —— 自动路由在提交后, 同型变体表单必须同构) */
    @TableField(value = "ext", typeHandler = JsonbTypeHandler.class)
    private String ext;

    /** 业务组件键 (控件化刀1; NULL = 纯自定义, 非空须在 ApprovalComponentEnum 值域;
     *  解绑落 null 须显式进 UPDATE —— MP updateById 默认跳过 null 列) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String component;

    /** 系统预设行 (内置 19 组件; 组件身份与删除恒锁 APR-1102/1101, 表单刀2 起可编辑) */
    private Boolean preset;

    /** 列表手工排序 (刀3 V266; NULL = 未排过排尾部, 读序 sort asc nulls last + form_type asc。
     *  排序写口走 Mapper.updateSortByType 单列 SQL —— 不走 updateById: 实体 component 列
     *  FieldStrategy.ALWAYS, patch 更新会把绑定键抹 null) */
    private Integer sort;

    /** 发起停发闸 (V269): TRUE = 发起清单不出现且提交口拒; 只挡新发起, 设计器/列表演示态
     *  不变。与 enabled 独立 (preset 行 enabled 只作展示态, 本列才是发起闸) */
    private Boolean applyHidden;

    /** 流程退役 (V279): TRUE = 流程设计清单与发起下拉不出现, 行保留 (历史单据/审批链/
     *  回写/模块内入口全部不动)。与 enabled (停用)/apply_hidden (停发) 三轴独立;
     *  提交口不读本列 (退役型直调 apply 与模块内发起照旧建单) */
    private Boolean retired;
}

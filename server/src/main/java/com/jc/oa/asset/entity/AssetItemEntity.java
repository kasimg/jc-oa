package com.jc.oa.asset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 固定资产单件台账 (V23 建表 + V35 补列, 接管) —— /assets 页单源。
 *
 * <p>一物一码: {@code code} 贴在机器上、建档后不可改 (save 编辑分支不收 code), 三格式并存
 * (ZC-2026-001 / AS0001 / 01-04-2026-00001) 照原站脏数据语义不修正; 编号人工化 (2026-10-20
 * 定案) 后建档手输 (非空 ≤32, 判重含软删), 存量 AS3 自动号原样保留。V35 补列
 * (org/dept/project/record_by) 逐列对照前端 AssetItem。</p>
 *
 * <p>折旧计提已整体下线 (AS2, oa-src 25dd267「折旧在 OA 外做」) —— depreciate/use_months/
 * residual_rate/dep_from 四参数列 V42 删, 台账只留 price 改语义「价格」; 入库审核已整体下线
 * (AS5, oa-src 3f48ec9) —— audited/audit_at/audit_by 三列 V43 删。AS6 (oa-src 2792ce9) 字段集改造:
 * lease/lease_to/use_to 三列 V44 增 (是否租赁 + 到期时间分两键, 界面一个日期框标签跟来源变);
 * warranty_to 列保留但<b>停止读写</b> (「保修至」不借壳给「到期时间」, 存量不清洗) ——
 * 本实体已无该字段, 读写全链不再触碰。
 * 持有人与状态也不落列,
 * 由 asset_log 现算 (本行 asset_log 只增不改)。
 * 审计: record_by 存建档人显示名 (created_by 是 BIGINT userId, 与前端 by 字符串名不同源);
 * 继承 {@link BaseEntity} = 软删 (主数据禁物理删), 注意 uk_asset_item_code 全表唯一、软删行仍占号
 * —— 编号判重预查走同口径 (AssetItemMapper.countCodeAny), 不撞索引。</p>
 */
@Getter
@Setter
@TableName("asset_item")
public class AssetItemEntity extends BaseEntity {

    /** 资产编号 (一物一码贴机器, 人工输入建档后不可改; 存量含 AS3 自动号/旧格式并存) */
    private String code;

    /** 名称 */
    private String name;

    /** 类别: 编码或中文名混存 (原站如此; 编号第二段来自编码) */
    private String cat;

    /** 型号 */
    private String model;

    /** 序列号 SN */
    private String sn;

    /** 购入日期 */
    private LocalDate buyOn;

    /** 价格 (不含税; AS2 折旧下线后台账唯一金额, 原「原值」改语义) */
    private BigDecimal price;

    /** 是否租赁: TRUE=租赁, FALSE/NULL=购买 (存量老档一律按购买理解, 不回填) */
    private Boolean lease;

    /** 是否易耗品: TRUE=易耗品, FALSE/NULL=固定资产 (V50 AB4; 存量按否不回填不清洗;
     *  交叉维度不进资产总数, 看板只作脚注) */
    private Boolean consumable;

    /** 是否公共: TRUE=公共资产 (空调/会议室电视等公用设施, V330); 纯性质标记, 与权限/数据域无关;
     *  FALSE/NULL=否 (存量按否不回填) */
    private Boolean isPublic;

    /** 租赁到期时间 (lease=TRUE 时界面那个日期框落的键) */
    private LocalDate leaseTo;

    /** 使用到期时间 (lease=FALSE/NULL 时界面那个日期框落的键) */
    private LocalDate useTo;

    /** 存放地 */
    private String place;

    /** 备注 */
    private String note;

    /** 使用部门 (界面词 2026-11-02 由「公司」改名, 列名/键名不动): 引 hros_department.id 文本
     *  (V325 自字典 assetOrg 行 id 切换, 回填=label→部门名精确匹配+三特例);
     *  NULL = 无归属 (受限账号不可见, admin/全部档可见) */
    private String org;

    /** 使用区域 (界面词 2026-11-02 由「使用部门」改名, 列名/键名/逻辑不动; 自由文本, '' = 不限) */
    private String dept;

    /** 使用项目 (prj_project.code; '' = 公共设备) */
    private String project;

    /** 建档人显示名 (前端 by; created_by 是 BIGINT 装不下姓名) */
    private String recordBy;
}

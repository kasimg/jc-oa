package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 工资项目 (V118 hros_sal_item + V120 引擎两列)。定义面最小单元: 名称 + 类别 (1 应发/2 扣项,
 * DB CHECK 双钉) + 样本四布尔属性 (参与应发/计税/参与实发/参与企业成本, payroll.md §2.2 全取证形态)
 * + 排序 + 启用 + 配置值 default_amount 与取值方式 value_kind (PayrollItemValueKindEnum)。
 * is_system 系统字段标记只由 V119 播种产生 (写侧恒 false 且编辑不碰, SAL-1005 禁删守卫的锚列,
 * 差异②见 PayrollErrorCode 类注释)。value_kind = 计算类型 (2026-11-09 组件化刀扩 1~8, 能力表单源
 * PayrollItemValueKindEnum; 自建可选 1/4~8, 2/3 只由播种指定防伪冒) + calc_config 项目配置 (V230, 审批
 * 「假种绑定」对应物: 日工资基数项 / 全勤奖项绑定, 形状见 PayrollItemCalcConfig)。
 */
@Getter
@Setter
@TableName(value = "hros_sal_item", autoResultMap = true)
public class PayrollItemEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 项目名 (未删行内唯一) */
    private String name;

    /** 类别 1 应发 / 2 扣项 (PayrollItemCategoryEnum) */
    private Integer category;

    /** 系统字段标记 (播种专属; 写侧不可置 true; is_ 前缀列名需显式映射) */
    @TableField("is_system")
    private Boolean system;

    /** 参与应发计算 */
    private Boolean includeGross;

    /** 计税 */
    private Boolean taxable;

    /** 参与实发计算 */
    private Boolean includeNet;

    /** 参与企业成本 */
    private Boolean includeCost;

    /** 排序 (0~9999 升序) */
    private Integer sortOrder;

    /** 启用开关 (停用 = 展示位口径, 本刀不拦模板快照引用) */
    private Boolean enabled;

    /** 项目配置值 (V120; 月计薪单生成时的初始列值, 员工级定薪后置〔自研定案〕) */
    private BigDecimal defaultAmount;

    /** 计算类型 (V120 起, V230 扩 1~8; PayrollItemValueKindEnum 能力表) */
    private Integer valueKind;

    /** 固定值分类 (V281: 1 基准值 / 2 每月手填; 非固定值恒 1, PayrollItemFixedModeEnum) */
    private Integer fixedValueMode;

    /** 项目配置 JSONB (V230; 计算类型的绑定位, 空对象 = 未配置) */
    @TableField(value = "calc_config", typeHandler = JsonbTypeHandler.class)
    private String calcConfig;
}

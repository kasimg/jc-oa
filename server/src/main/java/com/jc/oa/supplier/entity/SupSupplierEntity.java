package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商主档 (V9 sup_supplier + V12 headcount/agreement_no/credit_report_expiry + V31 invited_by)。
 * 列 → 前端键映射单源见 docs/api-contracts/suppliers.md §1; 金额禁 double (ArchUnit §2.6-6)。
 * 档案编号无 code 列 —— 前端 id = "S-" + 4 位零填充本表 id (契约 §1 与 D-proj 跨域口径一致)。
 */
@Getter
@Setter
@TableName("sup_supplier")
public class SupSupplierEntity extends BaseEntity {

    /** 供应商名称 (uk 唯一, 邀约查重 SUP-0001) */
    private String name;

    /** 1 企业 2 个人 (条件必填驱动; 邀约空壳存占位 1, 待完善态读侧归一 "") */
    private Integer teamType;

    /** 海外团队标志 (仅标志不联动, BR-SUP-8) */
    private Boolean overseas;

    /** 团队分类 → 前端 cat */
    private String category;

    /** 法人姓名 → 前端 legal (企业必填) */
    private String legalName;

    /** 法人身份证号 → 前端 legalIdNo (企业必填; 写侧与 person_id_no 同值镜像) */
    private String idCardNo;

    /** 法人身份证有效期 → 前端 legalIdExp (V183, 可空; OCR 国徽面识别回填目标, 不联动停登录) */
    private LocalDate legalIdExpiry;

    /** 注册地址 (国/省/市, 自由文本) → 前端 regAddr */
    private String registerCountry;

    /** 注册地址·省 → 前端 regAddr (V12 后三级未用, 预留) */
    private String registerProvince;

    /** 注册地址·市 → 前端 regAddr (V12 后三级未用, 预留) */
    private String registerCity;

    /** 注册详细地址 → 前端 addrDetail (NOT NULL, 空档存 "") */
    private String registerAddress;

    /** 注册资金(万) → 前端 capital (NOT NULL, 空档存 0) */
    private BigDecimal registeredCapital;

    /** 成立时间 → 前端 foundedAt (NOT NULL, 空档存哨兵 1970-01-01 → 读侧 "") */
    private LocalDate foundedOn;

    /** 首次合作时间 → 前端 firstCoop (可空) */
    private LocalDate firstCoopOn;

    /** 近一年合作收入占比(%) → 前端 revShare ("35%" 渲染; NOT NULL, 空档存 0) */
    private BigDecimal revenueSharePct;

    /** 上年度营收(万) → 前端 lastRevenue (可空, 读侧 null → 0) */
    private BigDecimal lastYearRevenue;

    /** 统一社会信用代码 → 前端 usci (企业必填唯一) */
    private String creditCode;

    /** 营业执照有效期 → 前端 licenseExp (企业必填, 可空) */
    private LocalDate licenseExpiry;

    /** 开票税点 (13/9/6/3/1) → 前端 taxRate ("6%" 渲染; 空档存占位 13, 待完善态读侧归一 "") */
    private Integer vatRate;

    /** 是否可开专票 → 前端 special */
    private Boolean specialInvoice;

    /** 是否签署合作协议 → 前端 agreement */
    private Boolean coopAgreement;

    /** 纳税信用级别 → 前端 credit */
    private String taxCreditLevel;

    /** 负责人证件类型 → 前端 idType (NOT NULL, 空档存 "") */
    private String personIdType;

    /** 负责人证件号码 (个人唯一约束载体, 本仓前端无独立键; 写侧与 id_card_no 同值镜像) */
    private String personIdNo;

    /** 负责人证件有效期 → 前端 idExp (NOT NULL, 空档存哨兵 1970-01-01; 2026-10-30 并轨后
     *  只服务个人档 —— 企业档材料过期闸改读 legal_id_expiry, 本列企业侧退役不再上送) */
    private LocalDate personIdExpiry;

    /** 档案状态 (V31 列注释): 0 启用 1 停用 2 待供应商完善 */
    private Integer status;

    /** 备注 (本仓 Supplier 接口无此键, 不出参) */
    private String remark;

    /** 人数 → 前端 people (V12) */
    private Integer headcount;

    /** 框架协议号 → 前端 agreementNo (V12) */
    private String agreementNo;

    /** 框架协议签署日期 → 前端 agreementSignedOn (V275, 可空) */
    private LocalDate agreementSignedOn;

    /** 信用报告到期日 → 前端 creditExp (V12, 可空) */
    private LocalDate creditReportExpiry;

    /** 邀约人显示名 (V31, 本仓邀约入驻流) */
    private String invitedBy;

    /** 抽屉未提交草稿全量快照 (V63 丙4; JSONB, 形状 = /change-submit 请求体; NULL=无草稿) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String draftPayload;
}

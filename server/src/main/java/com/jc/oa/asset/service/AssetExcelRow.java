package com.jc.oa.asset.service;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.annotation.CsvColumn;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产导入模板的声明式行实体: 一字段一列, 映射写在 {@link CsvColumn @CsvColumn}。
 * 字段序 = 解析与 patch 键序 (报错首因都跟它走); 编号人工化后编号列必读必判重
 * (缺号/超长/库内重含软删/批内重都行级拦, 见 AssetImportParser)。
 * lease 布尔 (空按购买收 false); consumable 布尔 (AB4: 空/否按否收 false, 与存量同一口径;
 * 值域外整行拦); 「到期时间」一格按 lease 落 leaseTo/useTo 哪个字段
 * (bind 层路由, 见 AssetImportBindUtils#bindDates); holder/firstOn 补记两列 (2026-10-21)
 * 不落实体, 走 ImportRow 直达写服务。仅存在于解析期, 不落库。
 */
@Getter
@Setter
public class AssetExcelRow {

    @CsvColumn(key = AssetConstants.ID)
    private String code;

    @CsvColumn(key = AssetConstants.NAME)
    private String name;

    @CsvColumn(key = AssetConstants.CAT, type = CsvColumn.Type.CAT)
    private String cat;

    @CsvColumn(key = AssetConstants.ORG, type = CsvColumn.Type.ORG)
    private String org;

    @CsvColumn(key = AssetConstants.MODEL)
    private String model;

    @CsvColumn(key = AssetConstants.SN)
    private String sn;

    @CsvColumn(key = AssetConstants.PLACE)
    private String place;

    @CsvColumn(key = AssetConstants.NOTE)
    private String note;

    @CsvColumn(key = AssetConstants.DEPT)
    private String dept;

    @CsvColumn(key = AssetConstants.PROJECT, type = CsvColumn.Type.PROJECT)
    private String project;

    @CsvColumn(key = AssetConstants.BUY_ON, type = CsvColumn.Type.DATE, label = AssetConstants.LABEL_BUY_ON)
    private LocalDate buyOn;

    @CsvColumn(key = AssetConstants.LEASE)
    private Boolean lease;

    @CsvColumn(key = AssetConstants.CONSUMABLE)
    private Boolean consumable;

    @CsvColumn(key = AssetConstants.IS_PUBLIC)
    private Boolean isPublic;

    @CsvColumn(key = AssetConstants.LEASE_TO, type = CsvColumn.Type.DATE)
    private LocalDate leaseTo;

    @CsvColumn(key = AssetConstants.USE_TO, type = CsvColumn.Type.DATE)
    private LocalDate useTo;

    @CsvColumn(key = AssetConstants.PRICE, type = CsvColumn.Type.NUM, label = AssetConstants.LABEL_PRICE)
    private BigDecimal price;

    /** 补记两列 (2026-10-21): 无 asset_item 落点 (回写实体时跳过), 由写服务落库段消费 ——
     *  持有人非空 ⇒ 同事务补一条 kind=领用 日志, who=此文本, created_at=firstOn */
    @CsvColumn(key = AssetConstants.HOLDER)
    private String holder;

    @CsvColumn(key = AssetConstants.FIRST_ON, type = CsvColumn.Type.DATE, label = AssetConstants.LABEL_FIRST_ON)
    private LocalDate firstOn;
}

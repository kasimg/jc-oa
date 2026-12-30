package com.jc.oa.asset.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * CSV 导入列声明: 模板列到行实体字段的映射单点 —— 一列一处。
 * 列定位 ({code AssetColumnEnum} 别名组)、归一类型、现值比对规则都由本注解驱动;
 * 加列只改 {@code AssetExcelRow} 一个字段, 不再散改解析/回写/比对三处。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface CsvColumn {

    /** 列键 (AssetConstants.*; 表头定位与 patch 键名共用) */
    String key();

    /** 报错用列名 (仅 DATE/NUM 的报错文案带列名) */
    String label() default "";

    /** 归一与比对类型 */
    Type type() default Type.TEXT;

    /** 列值归一类 */
    enum Type {
        /** 原文照存 (空 = 不改) */
        TEXT,
        /** 类别/公司字典列: 中文译码, 译不出报值域错 */
        CAT, ORG,
        /** 项目列: 项目名或 code 都认, 认不出原样存 */
        PROJECT,
        /** 日期列: Excel 序列号与斜杠形态都认 */
        DATE,
        /** 数值列: 千分位数字, 非负 */
        NUM
    }
}

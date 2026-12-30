package com.jc.oa.common.code;

/**
 * 发号域共享常量 (注册冲突告警), 收编自散落字面量。
 */
public final class CodeConstants {

    /** 注册表构建: 同域两贡献者 */
    public static final String ERR_DOMAIN_DUP = "发号域重复登记: ";
    /** 注册完成摘要 (log.info {} 占位走 SLF4J 原生) */
    public static final String LOG_REGISTERED = "next-code 发号域已注册 {}";

    /** 动态补零格式两半 (%0 + width + d) */
    /** 月份串去横线 */
    public static final String SEP_DASH = "-";

    private CodeConstants() {
    }
}

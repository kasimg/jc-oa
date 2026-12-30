package com.jc.oa.arch;

/**
 * 域段 (总纲 4b/19b/19d 跨域闸同粒度, 与 check-cross-domain-sql.sh domain_of 同口径): com.jc.oa 下第一段包名;
 * hros 按第二段子包细分 (hros.attendance/…, 2026-11-06 起子包 = 数据域); 非 com.jc.oa.* 返回 null。
 * 2026-11-06 数据域清欠期② 从 DomainBoundaryTest/DomainFacadeTest 两份同码抽出单源。
 */
final class DomainSegments {

    private static final String PREFIX = "com.jc.oa.";

    private DomainSegments() {
    }

    static String of(String packageName) {
        if (!packageName.startsWith(PREFIX)) {
            return null;
        }
        String rest = packageName.substring(PREFIX.length());
        int dot = rest.indexOf('.');
        String first = dot < 0 ? rest : rest.substring(0, dot);
        if ("hros".equals(first) && dot >= 0) {
            String rest2 = rest.substring(dot + 1);
            int dot2 = rest2.indexOf('.');
            return "hros." + (dot2 < 0 ? rest2 : rest2.substring(0, dot2));
        }
        return first;
    }
}

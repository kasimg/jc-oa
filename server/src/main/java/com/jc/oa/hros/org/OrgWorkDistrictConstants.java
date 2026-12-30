package com.jc.oa.hros.org;

import java.util.List;

/**
 * 工作地点区划字典 (小型省市表, 仅演示值)。
 *
 * <p>偏离说明 (V130 头注同源): 原站 province/city 用内部区划 id 体系, 有效值来源本轮
 * 不可观测 (§7.7「前端内置区划表未挖」)。沙箱改用 GB/T 2260 行政区划码的少量真实省市,
 * 覆盖几个演示城市即可, 不做全国全量区划, 也不引入第三方区划库。</p>
 */
public final class OrgWorkDistrictConstants {

    /** 城市行 (id = GB/T 2260 城市码) */
    public record City(String id, String name) {
    }

    /** 省份行 (id = GB/T 2260 省份码, cities = 该省演示城市) */
    public record Province(String id, String name, List<City> cities) {
    }

    /** 演示省市字典 (顺序即下拉展示顺序) */
    public static final List<Province> PROVINCES = List.of(
            new Province("110000", "北京市", List.of(
                    new City("110100", "北京市"))),
            new Province("310000", "上海市", List.of(
                    new City("310100", "上海市"))),
            new Province("320000", "江苏省", List.of(
                    new City("320100", "南京市"))),
            new Province("330000", "浙江省", List.of(
                    new City("330100", "杭州市"))),
            new Province("440000", "广东省", List.of(
                    new City("440100", "广州市"),
                    new City("440300", "深圳市"))));

    private OrgWorkDistrictConstants() {
    }
}

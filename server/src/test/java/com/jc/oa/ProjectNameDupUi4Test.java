package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * UI4 集成: 同客户项目名撞名拦截 (oa-src d31c5b6 翻案「整名手输、同客户撞名拦下让人改名」)。
 * create/update 整名相等即拦 (PRJ-0022, 带既有项目编号); 跨客户同名放行; update 排除自己;
 * 软删行不占名 (@TableLogic live-only)。前端零改动 (报错走现有错误信封展示)。
 *
 * <p>必填与展示统一 B1 (2026-10-19) 起 create 必带商务负责人且客户须有商务池 —— 载荷全改挂
 * 夹具客户池; 悬空档 (customer "") 的 create 从此被商务闸先拦 (PRJ-0018), 其「同组参与查重」
 * 口径仍留在 requireNameFree 的 isNull 分组里, 由 update 链老行保留。</p>
 */
class ProjectNameDupUi4Test extends ProjectPersonnelFixture {

    private static final String NAME = "UI4撞名项目";

    private String pool;
    private String pool2;

    @BeforeEach
    void seedBizPools() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner)"
                + " select 'UI4 第二池客户', 'PFC-UI4B', '林川', '林川' where not exists"
                + " (select 1 from cus_customer where code = 'PFC-UI4B')");
        jdbc.update("update cus_customer set biz_owners = '林川', biz_owner = '林川' where code = 'PFC-UI4B'");
        pool2 = String.valueOf(
                jdbc.queryForObject("select id from cus_customer where code = 'PFC-UI4B'", Long.class));
    }

    private String create(String name, String customer) {
        return post("/api/project/create", Map.of("name", name, "customer", customer,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01"));
    }

    private String update(String id, String name, String customer) {
        return post("/api/project/update", Map.of("id", id, "name", name,
                "customer", customer, "started", "2026-09-01", "pricing", List.of()));
    }

    /** 同客户撞名: 拦 + 报具体冲突 (带既有项目名与编号) */
    @Test
    void sameCustomerDupBlockedWithConcreteConflict() {
        String first = read(create(NAME, pool), "$.data.id", String.class);
        String json = create(NAME, pool);
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0022");
        assertThat(read(json, "$.message", String.class)).contains(NAME).contains(first);
    }

    /** 跨客户同名放行; 悬空档 (customer "") 的 create 被 B1 商务闸先拦 (PRJ-0018) */
    @Test
    void crossCustomerSameNameAllowed() {
        assertThat(read(create(NAME, pool2), "$.code", String.class)).isEqualTo("OK");
        String dangling = create(NAME, "");
        assertThat(read(dangling, "$.code", String.class))
                .as("B1 后 create 无客户 = 商务池判不了子集, 必填闸先于撞名闸").isEqualTo("PRJ-0018");
    }

    /** update 原名保存撞自己 → 排除自己放行; 改名撞同客户另一项目 → 拦 */
    @Test
    void updateSelfExcludedButOtherBlocked() {
        String id = read(create(NAME + "自撞", pool), "$.data.id", String.class);
        assertThat(read(update(id, NAME + "自撞", pool), "$.code", String.class)).isEqualTo("OK");
        read(create(NAME + "他行", pool), "$.data.id", String.class);
        assertThat(read(update(id, NAME + "他行", pool), "$.code", String.class)).isEqualTo("PRJ-0022");
    }

    /** 软删行不占名也不占号: 删后再建同名同客户放行, 且新项目跳过旧编号 */
    @Test
    void softDeletedRowDoesNotOccupyName() {
        String id = read(create(NAME + "软删", pool), "$.data.id", String.class);
        jdbc.update("update prj_project set deleted = true where code = ?", id);
        String json = create(NAME + "软删", pool);
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.id", String.class)).isNotEqualTo(id);
    }

    /** update 按目标客户查重 (换客户即使未改名), 未带客户时按当前客户查重 */
    @Test
    void updateChecksTargetCustomerAndOmittedCustomerUsesCurrent() {
        String a = read(create(NAME + "换客甲", pool), "$.data.id", String.class);
        String b = read(create(NAME + "换客乙", pool2), "$.data.id", String.class);
        // 跨客户同名允许: B 改名为 A 的名字但仍在 pool2
        assertThat(read(post("/api/project/update", Map.of("id", b, "name", NAME + "换客甲",
                "customer", pool2, "started", "2026-09-01")), "$.code", String.class)).isEqualTo("OK");
        String c = read(create(NAME + "换客乙", pool2), "$.data.id", String.class);
        // 未带客户: 按当前客户 pool2 查重, 撞 B 的名称
        String noCustomer = post("/api/project/update", Map.of("id", c, "name", NAME + "换客甲",
                "started", "2026-09-01"));
        assertThat(read(noCustomer, "$.code", String.class)).isEqualTo("PRJ-0022");
        // 换入已有同名项目的客户 pool: 按目标客户查重拒绝
        String move = post("/api/project/update", Map.of("id", b, "name", NAME + "换客甲",
                "customer", pool, "started", "2026-09-01"));
        assertThat(read(move, "$.code", String.class)).isEqualTo("PRJ-0022");
        assertThat(read(move, "$.message", String.class)).contains("同名");
        assertThat(a).isNotEqualTo(b);
    }
}

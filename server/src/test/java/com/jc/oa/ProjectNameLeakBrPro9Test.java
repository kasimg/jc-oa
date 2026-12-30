package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BR-PRO-9 升级闸集成 (2026-10-29): 项目名撞客户信息 create/update 即拦 (PRJ-0036)。别名剥离式
 * 与前端 projNameWarn 同式 —— 剥城市前缀/通用词后的核心词命中照样拦; 编辑时名字一字未改放行
 * (存量脏项目改别字段不卡死, 前端 ProjEditDrawer / app projNameIssue 同口径)。
 */
class ProjectNameLeakBrPro9Test extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    /** 夹具客户按代号段清场: 测试库类间共享, 泄露名单留着会误伤后面测试类的 create;
     *  项目行惰性无害 (闸只拿客户名比对项目名), 照 UI4 先例不清 */
    @AfterEach
    void cleanFixtures() {
        jdbc.update("delete from cus_customer where code like 'PFC-LEAK%'");
    }

    private String leakCustomer(String code, String name, String shortName) {
        jdbc.update("insert into cus_customer (name, code, short_name, biz_owners, biz_owner) values (?, ?, ?, '林川', '林川')",
                name, code, shortName);
        return code;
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

    /** 新建撞全称即拦: 文案带命中客户显示名与建议代号 (逐字同前端 projNameWarn) */
    @Test
    void createHittingFullNameBlocked() {
        leakCustomer("PFC-LEAK1", "声谷传媒有限公司", "声谷传媒");
        String json = create("声谷传媒一期", pool);
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0036");
        assertThat(read(json, "$.message", String.class)).contains("声谷传媒").contains("PFC-LEAK1");
    }

    /** 剥城市前缀与通用词后的核心词照样命中 (与前端别名剥离同式, 项目名写「云图」也算泄露) */
    @Test
    void aliasCoreStillBlocked() {
        leakCustomer("PFC-LEAK2", "马鞍山云图科技有限公司", "");
        String json = create("云图标注项目", pool);
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0036");
    }

    /** 干净项目名放行 (客户代号开头命不了任何别名) */
    @Test
    void cleanNameAllowed() {
        leakCustomer("PFC-LEAK3", "声谷传媒有限公司", "声谷传媒");
        assertThat(read(create("K1-语音标注一期", pool), "$.code", String.class)).isEqualTo("OK");
    }

    /** 编辑时名字一字未改放行: 存量脏行 (直插绕闸) 改别字段不卡死; 改名撞客户信息才拦 */
    @Test
    void updateUnchangedNameSkipsGate() {
        leakCustomer("PFC-LEAK4", "声谷传媒有限公司", "声谷传媒");
        String code = read(create("PFC-LEAK4-语音标注一期", pool), "$.data.id", String.class);
        jdbc.update("update prj_project set name = '声谷传媒老项目' where code = ?", code);
        assertThat(read(update(code, "声谷传媒老项目", pool), "$.code", String.class)).isEqualTo("OK");
        assertThat(read(update(code, "声谷传媒新项目", pool), "$.code", String.class)).isEqualTo("PRJ-0036");
    }
}

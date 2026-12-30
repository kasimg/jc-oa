package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 行创建时间契约回归 (OPT-B2 第三子项) —— 本仓是关系库 + BaseEntity，服务端戳 createdAt
 * 天然成立，但「成立」需要有人钉：一旦哪天有人把 createdAt 塞进写请求 DTO，或改宽
 * OaMetaObjectHandler 的 fill 范围，创建时间就会信客户端的钟、或被一次编辑抹掉。
 *
 * <p>这两条正是原站 MergeService.stampCreated / keepCreated
 * (java-app/.../write/MergeService.java:92-112) 存在的理由，落成对本仓形状的断言：</p>
 * <ul>
 *   <li>新增：请求体里带 createdAt 也不采纳，库里落服务端时间；</li>
 *   <li>编辑：不带 createdAt 的保存不得把原值清空。</li>
 * </ul>
 */
class RowTimestampTest extends CustomerTestSupport {

    /** 客户端瞎填的创建时间 —— 服务端必须无视它 */
    private static final String CLIENT_LIE = "1999-01-01 00:00:00";

    @Test
    void serverStampsCreatedAndEditKeepsIt() {
        String code = "RTS" + System.nanoTime();
        String body = "{\"name\":\"时间戳测试客户\",\"code\":\"" + code + "\",\"bizOwners\":[\"林川\"],"
                + "\"status\":\"启用\",\"note\":\"首次\",\"createdAt\":\"" + CLIENT_LIE + "\"}";
        String saved = postJson("/api/customer/save", body);
        String created = read(saved, "$.data.createdAt", String.class);
        String id = read(saved, "$.data.id", String.class);
        assertThat(created).as("服务端必须自己盖创建时间，不采信客户端传的 " + CLIENT_LIE).isNotBlank();
        assertThat(created).doesNotStartWith("1999");
        assertThat(createdAtOf(code)).isEqualTo(created);

        // 编辑：带 id、不带 createdAt 键，只改备注（2026-10-28 起商务负责人双侧必填, 编辑体同带名单）
        String edited = "{\"id\":\"" + id + "\",\"name\":\"时间戳测试客户\",\"code\":\"" + code
                + "\",\"bizOwners\":[\"林川\"],\"status\":\"启用\",\"note\":\"改过一次\"}";
        assertThat(read(postJson("/api/customer/save", edited), "$.code", String.class)).isEqualTo("OK");
        assertThat(createdAtOf(code)).as("一次编辑不得抹掉创建时间").isEqualTo(created);
    }

    /** bootstrap tables.customers 回读 (前端 hydrate 消费的同一层，不直连 mapper) */
    @SuppressWarnings("unchecked")
    private String createdAtOf(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("customers");
        Map<String, Object> row = rows.stream().filter(r -> code.equals(r.get("code"))).findFirst()
                .orElseThrow(() -> new AssertionError("bootstrap customers 里没有该行: " + code));
        return String.valueOf(row.getOrDefault("createdAt", ""));
    }
}

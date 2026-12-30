package com.jc.oa;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产编号占号场景集成 (FX4 沿革): uk_asset_item_code 全表唯一、软删行仍占号 ——
 * 编号人工化后应用层预查走同口径 (AssetItemMapper.countCodeAny 含软删), 删档重录同号
 * 折 AST-0025 指名拒; DupKeyGuard 撞号翻译留作预查与落库之间并发窗口的兜底
 * (映射表钉在 {@link DupKeyGuardTest}, 并发窗口集成测不出)。
 * 夹具 @BeforeEach 清两表, 占位行不跨用例泄漏。
 */
class AssetWriteDupKeyTest extends AssetTestSupport {

    @Test
    void softDeletedCodeOccupantFoldsToBusinessCode() {
        // 先录一号 → 软删占住 → 同号再录: 预查含软删行, 指名拒 (AST-0025) 而不是裸 SYS-500
        String body = """
                {"id":"","code":"FX4-001","name":"FX4占号翻译冒烟","org":"总经办","cat":"BJBDN","model":"X1","sn":"SN-FX4",
                 "buyOn":"2026-10-04","price":8888,"lease":false,"leaseTo":"","useTo":"","place":"3楼",
                 "dept":"","project":"","note":""}""";
        String first = postJson("/api/asset/save", body);
        assertThat(read(first, "$.code", String.class)).isEqualTo("OK");
        jdbc.update("update asset_item set deleted = true where code = 'FX4-001'");
        String json = postJson("/api/asset/save", body);
        assertThat(read(json, "$.code", String.class)).isEqualTo("AST-0025");
        assertThat(read(json, "$.message", String.class))
                .isEqualTo("编号「FX4-001」已经有一件了 —— 已删除的旧档也占号，请换一个");
    }
}

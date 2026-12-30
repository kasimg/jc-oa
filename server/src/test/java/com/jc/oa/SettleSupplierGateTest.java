package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算发起供应商状态闸 (STL-0021): 仅启用 (status=0) 供应商可发起结算, 待完善/停用拒,
 * 草稿一体无豁免 (照 {@link com.jc.oa.settle.service.SettlePricingGate} STL-0020 先例);
 * 档案查无沿用 STL-0005 不动。既有 create 用例桩全走 insertSup 默认 status=0, 零误伤。
 * 单档翻状态 (同一供应商走完 2→1→0) —— 证明闸读的是活状态, 也避开 uk_sup_contact_phone
 * (insertSup 桩固定手机号, 一测多档会撞唯一约束)。
 */
public class SettleSupplierGateTest extends SettleTestSupport {

    @Test
    void createRejectsNotEnabledSupplierDraftOrNot() {
        insertProject(9101, "PRJ-Q1", "状态闸项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        // 待完善 (status=2) → STL-0021 逐字 (档案名+状态中文名)
        insertSup(9101, "结算闸待完善档", "张三", "4402****9101", 2);
        String shell = post("/api/settle/create", body("S-9101", false));
        assertThat(code(shell)).isEqualTo("STL-0021");
        assertThat(message(shell))
                .isEqualTo("供应商「结算闸待完善档」待供应商完善，需完善信息并通过确认后再发起结算");
        // 草稿一体: asDraft=true 同拒, 且拒在写库前
        assertThat(code(post("/api/settle/create", body("S-9101", true)))).isEqualTo("STL-0021");
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_apply where supplier_id = 9101", Integer.class)).isZero();
        // 停用 (status=1) → STL-0021
        jdbc.update("update sup_supplier set status = 1 where id = 9101");
        assertThat(message(post("/api/settle/create", body("S-9101", false))))
                .isEqualTo("供应商「结算闸待完善档」停用，需完善信息并通过确认后再发起结算");
        // 启用 (status=0) → 放行
        jdbc.update("update sup_supplier set status = 0 where id = 9101");
        assertThat(code(post("/api/settle/create", body("S-9101", false)))).isEqualTo("OK");
    }

    private Map<String, Object> body(String sup, boolean asDraft) {
        return Map.of(
                "proj", "PRJ-Q1", "sup", sup, "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 1,
                        "price", 1, "amount", "", "bonus", 0, "note", "")),
                "asDraft", asDraft);
    }
}

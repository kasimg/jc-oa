package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算发起供应商材料过期闸 (STL-0022, 必填与展示统一 B3 定案 5): 材料已过期的供应商
 * 不得发起结算 (判定单源 SupplierMapping.materialExpired 与前端 materialRows 同口径),
 * 材料续期后放行; 在途单不经本闸 (历史事实不卡死, 照 STL-0021 create-only 口径 ——
 * 本闸只挂 create 唯一校验入口, /pass 不查供应商材料)。
 */
public class SettleSupplierMaterialGateTest extends SettleTestSupport {

    @Test
    void createRejectsExpiredSupplierThenAllowsAfterRenewal() {
        insertSup(9102, "材料过期闸供应商", "张三", "4402****9102");
        insertProject(9102, "PRJ-MAT1", "材料过期闸项目");
        insertSupItem(9102, 9102, "语音转写", "条", "");
        Map<String, Object> body = Map.of(
                "proj", "PRJ-MAT1", "sup", "S-9102", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 1,
                        "price", 1, "amount", "", "bonus", 0, "note", "")),
                "asDraft", false);
        expireLicense(9102);
        String blocked = post("/api/settle/create", body);
        assertThat(code(blocked)).isEqualTo("STL-0022");
        assertThat(message(blocked)).isEqualTo("供应商「材料过期闸供应商」材料已过期，更新材料后再发起结算");
        // 材料续期 (= 供应商档案更新落库) → 放行
        renewLicense(9102);
        assertThat(code(post("/api/settle/create", body))).isEqualTo("OK");
    }

    @Test
    void inFlightApplyOfExpiredSupplierIsNotBlocked() {
        insertSup(9103, "在途过期供应商", "张三", "4402****9103");
        long projectId = insertProject(9103, "PRJ-MAT2", "在途过期项目");
        String id = "SA-2609-MAT1";
        insertApply(9303, id, 9103, "在途过期供应商", projectId, "2026-09", 1, 1, "镇江嘉创", 3, "100");
        jdbc.update("update prj_project set biz_owners = ?::jsonb, biz_owner = ? where id = ?",
                "[\"" + SMOKE_NAME + "\"]", SMOKE_NAME, projectId);
        // 申请建好之后档案材料才过期: 在途单推进是历史事实, 不被新闸卡死
        expireLicense(9103);
        assertThat(code(post("/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
    }

    private void expireLicense(long supId) {
        jdbc.update("update sup_supplier set license_expiry = DATE '2020-01-01' where id = ?", supId);
    }

    private void renewLicense(long supId) {
        jdbc.update("update sup_supplier set license_expiry = DATE '2030-01-01' where id = ?", supId);
    }
}

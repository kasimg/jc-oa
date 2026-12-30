package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 法人证件号码 (idNo → person_id_no) 读写与 diff 接线测试 (F105 / SRC biz/supplierEdit.js SUP_FORM idNo 格)。
 *
 * 库里 person_id_no 从 V9 起就是显式列 (个人类型的唯一去重键), 但读侧从来不下发 idNo、
 * 写侧只会把法人证件号镜像进去 —— 于是「法人证件号码」(原「负责人证件号码」, 2026-10-30 并轨冠「法人」)
 * 这一格在应用里对企业档压根不存在 (only:person)。本类钉的就是接线后的三件事:
 * 各归各的列 (idNo 不再被 legalIdNo 覆盖)、键缺省 = 不改动 (镜像只对不带 idNo 的老调用方生效)、
 * diff 出中文 label 行。
 */
public class SupplierIdNoF105Test extends SupplierTestSupport {

    @Test
    void readRowCarriesIdNoFromPersonColumn() {
        insertSupplier(930, "证件号档甲", 0);
        Map<String, Object> row = supplierRow("S-0930");
        // insertSupplier 桩把 person_id_no 写成 IDNO930: 读侧原样下发, 不再只在 legalIdNo 里露一次
        assertThat(row).containsEntry("idNo", "IDNO930");
    }

    @Test
    void idNoAndLegalIdNoLandInTheirOwnColumns() {
        insertSupplier(931, "证件号档乙", 0);
        Map<String, Object> body = profileBody("S-0931", "证件号档乙");
        body.put("idNo", "PERSON-931-ONLY");
        Map<String, Object> row = read(post("/api/supplier/save", body), "$.data", Map.class);
        // 两格各归各的列: 法人身份证号仍取 legalIdNo, 负责人证件号码取 idNo (互不覆盖)
        assertThat(row).containsEntry("legalIdNo", "110101199003070003").containsEntry("idNo", "PERSON-931-ONLY");
        assertThat(jdbc.queryForObject(
                "select person_id_no from sup_supplier where id = 931", String.class))
                .isEqualTo("PERSON-931-ONLY");
    }

    @Test
    void missingIdNoKeyKeepsLegalMirrorAndChangesNothing() {
        insertSupplier(932, "证件号档丙", 0);
        // 不带 idNo 键 (老调用方 / 企业档表单里这一格不渲染): 沿用改造前的镜像口径
        Map<String, Object> row = read(post("/api/supplier/save", profileBody("S-0932", "证件号档丙")),
                "$.data", Map.class);
        assertThat(row).containsEntry("idNo", "110101199003070003");
        // 再提交一次同样的快照: 键缺省不许把已有值清成空串
        Map<String, Object> again = read(post("/api/supplier/save", profileBody("S-0932", "证件号档丙")),
                "$.data", Map.class);
        assertThat(again).containsEntry("idNo", "110101199003070003");
    }

    @Test
    void explicitEmptyIdNoClearsColumn() {
        insertSupplier(933, "证件号档丁", 0);
        Map<String, Object> with = profileBody("S-0933", "证件号档丁");
        with.put("idNo", "PERSON-933");
        post("/api/supplier/save", with);
        Map<String, Object> clear = profileBody("S-0933", "证件号档丁");
        clear.put("idNo", "");
        Map<String, Object> row = read(post("/api/supplier/save", clear), "$.data", Map.class);
        // A10 同口径: 显式空串 = 清空, 回读空串而不是字符串 "null"
        assertThat(row).containsEntry("idNo", "");
    }

    @Test
    void personTypeChangeSubmitDiffsIdNoAndConfirmWritesMain() {
        insertSupplier(934, "证件号档戊", 0);
        Map<String, Object> base = profileBody("S-0934", "证件号档戊");
        base.put("type", "个人");
        base.put("idNo", "PERSON-934-OLD");
        post("/api/supplier/save", base);
        Map<String, Object> submit = profileBody("S-0934", "证件号档戊");
        submit.put("type", "个人");
        submit.put("idNo", "PERSON-934-NEW");
        Map<String, Object> submitted = read(post("/api/supplier/change-submit", submit),
                "$.data", Map.class);
        // 提交不改主档
        assertThat(submitted).containsEntry("idNo", "PERSON-934-OLD");
        Map<String, Object> req = (Map<String, Object>) ((List<?>) submitted.get("changeReqs")).get(0);
        List<?> fields = (List<?>) req.get("fields");
        assertThat(fields).anyMatch(f -> {
            Map<String, Object> m = (Map<String, Object>) f;
            return "idNo".equals(m.get("k")) && "法人证件号码".equals(m.get("label"))
                    && "PERSON-934-OLD".equals(m.get("from"))
                    && "PERSON-934-NEW".equals(m.get("to"));
        });
        read(post("/api/supplier/change-review", Map.of("id", "S-0934",
                "req", req.get("id"), "action", "confirm")), "$.data", Map.class);
        assertThat(supplierRow("S-0934")).containsEntry("idNo", "PERSON-934-NEW");
        // 逐格留痕用中文 label (详情页「信息变更」与商务直改同一份拼法; 2026-10-30 并轨冠「法人」)
        assertThat(((List<?>) supplierRow("S-0934").get("logs"))).anyMatch(l -> {
            Map<String, Object> m = (Map<String, Object>) l;
            return "法人证件号码".equals(m.get("field"))
                    && "PERSON-934-NEW".equals(m.get("to"));
        });
    }
}

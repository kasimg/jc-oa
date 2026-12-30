package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 平铺计价维度判重 (2026-12-17 口径统一): 队列 + 备注进入维度键; 同类型/单位/备注不同
 * 并存为两条; 带 comboId 改备注按 id 原地更新保 baseDone 与行数。
 */
public class ProjectFlatPricingRemarkTest extends PricingChainSupport {

    @Test
    void flatUpdateRemarkKeepsComboIdWithStageComboId() {
        String s1 = "备注维度" + sfx;
        String cs = saveStage("备注维度客户" + sfx, List.of(s1));
        String create = createFlat("备注维度项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 12, "单镜头", List.of(price(s1, 20, 0))),
                row(cs, "语音转写", "条", null, 10, 100, 12, "多镜头", List.of(price(s1, 24, 0)))));
        assertThat(code(create)).isEqualTo("OK");
        assertThat(list(create, "$.data.pricingRows")).hasSize(2);
        String code = read(create, "$.data.id", String.class);
        String comboId = jdbc.queryForObject("select p.id::text from prj_pricing p "
                + "join prj_project j on j.id = p.project_id where j.code = ? "
                + "and p.supplier_id is null and p.remark = '单镜头' and not p.deleted", String.class, code);
        jdbc.update("update prj_pricing set base_done = 5 where id = ?::bigint", comboId);
        Map<String, Object> sp = new LinkedHashMap<>();
        sp.put("stage", s1);
        sp.put("ap", 20);
        sp.put("doneManual", 0);
        sp.put("comboId", comboId);
        String upd = updateFlat(code, "备注维度项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 12, "单镜头-4K", List.of(sp)),
                row(cs, "语音转写", "条", null, 10, 100, 12, "多镜头", List.of(price(s1, 24, 0)))));
        assertThat(code(upd)).as(upd).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select base_done from prj_pricing where id = ?::bigint",
                BigDecimal.class, comboId)).isEqualByComparingTo("5");
        assertThat(jdbc.queryForObject("select remark from prj_pricing where id = ?::bigint",
                String.class, comboId)).isEqualTo("单镜头-4K");
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing p "
                + "join prj_project j on j.id = p.project_id where j.code = ? "
                + "and p.supplier_id is null and not p.deleted", Long.class, code)).isEqualTo(2L);
    }
}
package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 打款公司指向字典 (2026-12-17 刀 锚点 3.1 #4/#5/#7): 字典 payer 行是打款公司唯一维护入口 ——
 * 新短名落申请时惰性登记一行 settle_payer (code = DICT + 字典行 id);
 * 字典与 settle_payer 都查无 → STL-0036 拒绝 (不再静默兜底首行);
 * 同短名重复解析幂等 (不插第二行); 草稿未选 payer → STL-0005 (全流程必填, 无首行兜底, 2026-12-17 刀 2)。
 */
public class SettlePayerDictTest extends SettleTestSupport {

    /** 字典 payer 行 (本测自造, 收尾自清 —— 夹具不擦 sys_dict_data) */
    private static final String NEW_PAYER = "金华嘉创";

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanDictRows() {
        jdbc.update("delete from sys_dict_data where dict_type = 'payer' and dict_label = ?", NEW_PAYER);
        jdbc.update("delete from settle_payer where name = ?", NEW_PAYER);
    }

    @Test
    void dictPayerRegistersLazilyIdempotentlyAndUnknownRejects() {
        ensureFixtures();
        long dictId = insertDictPayer(NEW_PAYER, "金华嘉创网络科技有限公司", "金华市双龙南街 1 号", "0579-8000****");

        // ① 字典有新行、settle_payer 无 → 惰性登记一行, id 落申请
        String first = createWithPayer(NEW_PAYER);
        assertThat(code(first)).isEqualTo("OK");
        Long payerId = payerIdOf(applyCode(first));
        Map<String, Object> payer = jdbc.queryForMap(
                "select code, name, full_name, address, tel from settle_payer where id = ?", payerId);
        assertThat(payer).containsEntry("code", "DICT" + dictId).containsEntry("name", NEW_PAYER)
                .containsEntry("full_name", "金华嘉创网络科技有限公司")
                .containsEntry("address", "金华市双龙南街 1 号").containsEntry("tel", "0579-8000****");

        // ② 幂等: 同短名第二单命中同一行, settle_payer 不增行
        String second = createWithPayer(NEW_PAYER);
        assertThat(code(second)).isEqualTo("OK");
        assertThat(payerIdOf(applyCode(second))).isEqualTo(payerId);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_payer where name = ?", Integer.class, NEW_PAYER)).isEqualTo(1);

        // ③ 字典与 settle_payer 都查无 → STL-0036 (不落库成首行镇江嘉创)
        assertThat(code(createWithPayer("查无此公司"))).isEqualTo("STL-0036");

        // ④ 草稿同样必填: 空 payer → STL-0005 (无首行兜底, 不落库)
        Integer beforeDraft = jdbc.queryForObject("select count(*) from settle_apply", Integer.class);
        assertThat(code(createDraft())).isEqualTo("STL-0005");
        assertThat(jdbc.queryForObject("select count(*) from settle_apply", Integer.class)).isEqualTo(beforeDraft);
    }

    private long insertDictPayer(String label, String full, String addr, String tel) {
        String ext = "{\"full\":\"" + full + "\",\"addr\":\"" + addr + "\",\"tel\":\"" + tel + "\"}";
        Long id = jdbc.queryForObject("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, "
                + "status, ext_json) values ('payer', ?, ?, 99, 0, ?::jsonb) returning id",
                Long.class, label, label, ext);
        return id == null ? 0L : id;
    }

    private String applyCode(String body) {
        return JsonPath.read(body, "$.data.id");
    }

    private Long payerIdOf(String code) {
        return jdbc.queryForObject("select payer_id from settle_apply where code = ?", Long.class, code);
    }

    private String createWithPayer(String payer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", "PRJ-Q1");
        body.put("sup", "S-9101");
        body.put("month", "2026-09");
        body.put("payMonth", "2026-09");
        body.put("way", "月末全付");
        body.put("payer", payer);
        body.put("lines", List.of(line()));
        body.put("asDraft", false);
        return post("/api/settle/create", body);
    }

    private String createDraft() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", "PRJ-Q1");
        body.put("sup", "S-9101");
        body.put("month", "2026-09");
        body.put("payMonth", "2026-09");
        body.put("way", "月末全付");
        body.put("lines", List.of(line()));
        body.put("asDraft", true);
        return post("/api/settle/create", body);
    }

    private Map<String, Object> line() {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("type", "内容审核");
        line.put("unit", "条");
        line.put("qty", 10);
        line.put("price", 1);
        line.put("amount", "");
        line.put("bonus", 0);
        line.put("note", "");
        return line;
    }

    /** 桩缺则补 (同 SettleApplyFlowTest 口径: 供应商+项目+计价组合行) */
    private void ensureFixtures() {
        Integer n = jdbc.queryForObject("select count(*) from sup_supplier where id = 9101", Integer.class);
        if (n == null || n == 0) {
            insertSup(9101, "流测供应商", "张三", "4402****9101");
            insertProject(9101, "PRJ-Q1", "流测项目");
            insertSupItem(9101, 9101, "内容审核", "条", "");
        }
    }
}

package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算域计价数据完整性闸 (STL-0020 / STL-0025), 草稿/提交一体、一视同仁无 admin 基线豁免
 * (与行级资格/节点身份那类权限闸不同), 判据通道照 {@link com.jc.oa.settle.service.SettleBizApproveGate}
 * 跨域先例 (SettleProjectRefMapper 跨域只读投影):
 * - STL-0020 项目未配置自身计价行 (prj_pricing 无 supplier_id IS NULL 行) → 拒, 补自身行放行;
 * - STL-0025 明细 (type,unit,stage) 不在该供应商项目计价条目里 → 拒, 供应商未绑定项目 = 组合集空同拒
 *   (一闸两用); 对齐 web 明细只从 settleCombos 展开的 BR-STL-9 口径, 在途单不拦。
 * 放行侧常态由 SettleApplyFlowTest 等既有用例 (夹具带供应商计价行) 覆盖。
 */
public class SettlePricingGateTest extends SettleTestSupport {

    @Test
    void createRejectsProjectWithoutSelfPricingThenAllowsAfterInsert() {
        insertSup(9101, "闸测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "计价闸项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        // 项目桩默认带自身计价行, 先删自身行 (只删 supplier_id IS NULL, 保住供应商组合行) 出「未配置」态
        jdbc.update("delete from prj_pricing where project_id = ? and supplier_id is null", 9101);
        String blocked = post("/api/settle/create", body("语音转写", ""));
        assertThat(code(blocked)).isEqualTo("STL-0020");
        assertThat(message(blocked))
                .isEqualTo("项目尚未配置计价，请先到项目详情 → 编辑 → 计价配置 补录，再进行本操作");
        // 补自身行 (直插 = 项目详情 → 编辑 → 计价配置 落库产物) → 放行
        insertSelfItem(9101, "语音转写", "条", "");
        assertThat(code(post("/api/settle/create", body("语音转写", "")))).isEqualTo("OK");
    }

    /** STL-0025: 组合不在供应商计价里逐行点名; 补计价行放行; 带环节三键全对齐才算命中 */
    @Test
    void createRejectsLineComboOutsideSupplierPricing() {
        insertSup(9101, "组合闸供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "组合闸项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
        insertSelfItem(9101, "语音转写", "条", "");
        insertSelfItem(9101, "标注", "条", "");
        // 行组合不在供应商计价 (供应商只挂了「语音转写/条」) → STL-0025 逐字
        String blocked = post("/api/settle/create", body("标注", ""));
        assertThat(code(blocked)).isEqualTo("STL-0025");
        assertThat(message(blocked)).isEqualTo("「标注」的计价组合不在该供应商的项目计价里");
        // 补供应商计价行 → 放行
        insertSupItem(9101, 9101, "标注", "条", "");
        assertThat(code(post("/api/settle/create", body("标注", "")))).isEqualTo("OK");
        // 同 type/unit 但环节不同 = 另一组合, 照样拒 (三键口径)
        String staged = post("/api/settle/create", body("语音转写", "主体阶段"));
        assertThat(code(staged)).isEqualTo("STL-0025");
        assertThat(message(staged)).isEqualTo("「语音转写」的计价组合不在该供应商的项目计价里");
        insertSupItem(9101, 9101, "语音转写", "条", "主体阶段");
        assertThat(code(post("/api/settle/create", body("语音转写", "主体阶段")))).isEqualTo("OK");
    }

    /** STL-0025 一闸两用: 供应商未绑定该项目 (组合集为空) 即拒 —— 启用档+项目有自身计价也过不了 */
    @Test
    void createRejectsSupplierNotBoundToProject() {
        insertSup(9101, "未绑定供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "未绑定项目");
        insertSelfItem(9101, "语音转写", "条", "");
        String blocked = post("/api/settle/create", body("语音转写", ""));
        assertThat(code(blocked)).isEqualTo("STL-0025");
        assertThat(message(blocked)).isEqualTo("「语音转写」的计价组合不在该供应商的项目计价里");
    }

    private Map<String, Object> body(String type, String stage) {
        return Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", type, "unit", "条", "stage", stage, "qty", 1,
                        "price", 1, "amount", "", "bonus", 0, "note", "")),
                "asDraft", false);
    }
}

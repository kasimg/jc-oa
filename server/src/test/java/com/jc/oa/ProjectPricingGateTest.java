package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 计价配置闸 (PRJ-0033/0024/0025) 与供应商档案闸 (PRJ-0031/0032/0034):
 * 项目未配置自身计价行 (prj_pricing 无 supplier_id IS NULL 行) → party-add / pricing-save /
 * daily-add 三写口全拒; 供应商侧条目组合须 ⊆ 自身行组合集合; pricing-save 要求供应商已在项目;
 * party-add 要求供应商档案存在、仅启用 (status=0, 待完善/停用拒) 且材料未过期 (PRJ-0034,
 * 判定单源 SupplierMapping.materialExpired)。
 * 放行侧由 ProjectPricingWriteTest / ProjectWriteTest 既有用例 (已补自身行夹具) 覆盖。
 */
public class ProjectPricingGateTest extends ProjectTestSupport {

    @Test
    void unconfiguredProjectBlocksAllThreeWrites() {
        String code = insertProject("PR-GATE-1", "计价闸冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        Map<String, Object> party = Map.of("id", code, "sup", "S-0001", "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 10)));
        assertThat(read(post("/api/project/party-add", party), "$.code", String.class)).isEqualTo("PRJ-0033");
        assertThat(read(post("/api/project/pricing-save", party), "$.code", String.class)).isEqualTo("PRJ-0033");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code,
                "date", "2026-01-01", "items", List.of())), "$.code", String.class)).isEqualTo("PRJ-0033");
        // update 补自身行 (直插 = replaceCustomerPricing 全量重写产物) 后放行
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        insertSelfItem(pid, "文本情感", "张", "");
        String json = post("/api/project/party-add", Map.of("id", code, "sup", "S-0001",
                "items", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 10),
                        Map.of("type", "文本情感", "unit", "张", "stage", "", "ap", 5))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code,
                "date", "2026-01-01", "items", List.of())), "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void partyAddRejectsComboOutsideSelfRowsAsPrj0024() {
        String code = insertProject("PR-GATE-2", "组合越界冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        assertThat(read(post("/api/project/party-add", Map.of("id", code, "sup", "S-0001", "items",
                List.of(Map.of("type", "内容审核", "unit", "条", "stage", "标注", "ap", 8)))),
                "$.code", String.class)).isEqualTo("PRJ-0024");
        // 组合 ⊆ 自身行 → 放行
        assertThat(read(post("/api/project/party-add", Map.of("id", code, "sup", "S-0001", "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 8)))),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void dailyAddRejectsUnitOutsideSelfRowsAsPrj0038() {
        String code = insertProject("PR-GATE-DAILY-UNIT", "日报单位闸冒烟项目", 1, null);
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "items", List.of(Map.of("type", "语音转写", "unit", "小时", "qty", 10)))),
                "$.code", String.class))
                .as("直调绕过 app 的选项收窄也拦 (2026-11-01 对齐 assertCombosInSelf 口径)")
                .isEqualTo("PRJ-0038");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "items", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 10)))),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void pricingSaveRejectsSupplierNotInProjectAsPrj0025() {
        String code = insertProject("PR-GATE-3", "供应商不在项目冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        // 项目已配置、组合也在自身行内, 但 S-0001 没进过本项目 → PRJ-0025
        assertThat(read(post("/api/project/pricing-save", Map.of("id", code, "sup", "S-0001", "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 9)))),
                "$.code", String.class)).isEqualTo("PRJ-0025");
    }

    @Test
    void partyAddRequiresEnabledSupplierProfile() {
        String code = insertProject("PR-GATE-4", "供应商状态闸冒烟项目", 1, null);
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        // 档案查无 → PRJ-0031 (带档案编号)
        String missing = post("/api/project/party-add", partyReq(code, "S-9001"));
        assertThat(read(missing, "$.code", String.class)).isEqualTo("PRJ-0031");
        assertThat(read(missing, "$.message", String.class)).isEqualTo("供应商「S-9001」档案不存在");
        // 待完善 (status=2) → PRJ-0032 (状态中文名逐字; 档名带域前缀防他域同名档撞 uk_sup_supplier_name)
        insertSupplier(9002, "项目闸待完善档", 2);
        String shell = post("/api/project/party-add", partyReq(code, "S-9002"));
        assertThat(read(shell, "$.code", String.class)).isEqualTo("PRJ-0032");
        assertThat(read(shell, "$.message", String.class)).isEqualTo(
                "供应商「项目闸待完善档」待供应商完善，需完善信息并通过确认后再添加为项目供应商");
        // 停用 (status=1) → PRJ-0032
        insertSupplier(9003, "项目闸停用档", 1);
        assertThat(read(post("/api/project/party-add", partyReq(code, "S-9003")), "$.code", String.class))
                .isEqualTo("PRJ-0032");
        // 启用 (status=0) → 放行
        insertSupplier(9004, "项目闸启用档", 0);
        assertThat(read(post("/api/project/party-add", partyReq(code, "S-9004")), "$.code", String.class))
                .isEqualTo("OK");
        // 被拒请求发生在写库前: 本项目无被拒供应商的 party 行
        assertThat(pricingMapper.selectCount(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pidOf(code))
                .eq(PrjPricingEntity::getSupplierId, 9002L))).isZero();
    }

    @Test
    void partyAddRejectsExpiredMaterialsAsPrj0034() {
        String code = insertProject("PR-GATE-5", "材料过期闸冒烟项目", 1, null);
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        insertSupplier(9006, "项目闸材料过期档", 0);
        jdbc.update("update sup_supplier set license_expiry = DATE '2020-01-01' where id = ?", 9006L);
        String blocked = post("/api/project/party-add", partyReq(code, "S-9006"));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0034");
        assertThat(read(blocked, "$.message", String.class)).isEqualTo(
                "供应商「项目闸材料过期档」材料已过期，更新材料后再添加为项目供应商");
        // 材料续期 (= 供应商档案更新落库) → 放行
        jdbc.update("update sup_supplier set license_expiry = DATE '2030-01-01' where id = ?", 9006L);
        assertThat(read(post("/api/project/party-add", partyReq(code, "S-9006")),
                "$.code", String.class)).isEqualTo("OK");
    }

    private Map<String, Object> partyReq(String code, String sup) {
        return Map.of("id", code, "sup", sup, "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 1)));
    }

    private long pidOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
    }
}

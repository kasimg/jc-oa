package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商材料过期判定单源边界 (必填与展示统一 B3 定案 5): 判定与 web/src/biz/supplier.ts
 * materialRows 同口径 —— 哨兵 1970-01-01 / null = 未维护不拦, 今天与 ≤30 天 soon 不拦,
 * 任一源 left&lt;0 = 过期拦; 个人类型无营业执照不拦。2026-10-30 并轨: 证件有效期按团队类型
 * 取列 —— 企业 = legal_id_expiry (V185 顶替 person_id_expiry 的闸位), 个人 = person_id_expiry,
 * 企业档 person_id_expiry 无论何值不再参与判定。闸的集成行为另见
 * ProjectPricingGateTest (PRJ-0034) / SettleSupplierMaterialGateTest (STL-0022)。
 * 基准日一律走 OaTime.today() (与判定同一时钟, 跨零点不 flake)。
 */
public class SupplierMaterialExpiredTest {

    private static final LocalDate SENTINEL = SupplierMapping.EMPTY_DATE;

    /** 参形简写: (teamType, license, legalId, personId, credit, contract) */
    private static boolean expired(Integer teamType, LocalDate license, LocalDate legalId,
            LocalDate personId, LocalDate credit, LocalDate contract) {
        return SupplierMapping.materialExpired(teamType, license, legalId, personId, credit, contract);
    }

    @Test
    void nullAndSentinelNeverBlock() {
        assertThat(expired(1, null, null, null, null, null)).isFalse();
        assertThat(expired(1, SENTINEL, SENTINEL, SENTINEL, SENTINEL, SENTINEL)).isFalse();
        // 哨兵与 null 混存 (license 可空列 null / person_id_expiry NOT NULL 哨兵) 同样不拦
        assertThat(expired(1, null, SENTINEL, null, SENTINEL, null)).isFalse();
    }

    @Test
    void todayAndSoonNeverBlock() {
        LocalDate today = OaTime.today();
        assertThat(expired(1, today, today, today, today, today)).isFalse();
        assertThat(expired(1, today.plusDays(30), today.plusDays(1),
                today.plusDays(30), today.plusDays(100), null)).isFalse();
    }

    @Test
    void anyExpiredSourceBlocks() {
        LocalDate yesterday = OaTime.today().minusDays(1);
        assertThat(expired(1, yesterday, null, null, null, null)).isTrue();
        assertThat(expired(1, null, yesterday, null, null, null)).isTrue();
        assertThat(expired(1, null, null, null, yesterday, null)).isTrue();
        // 合同源过期拦 (将来合同表落地后由消费域投影传入; 与哨兵/soon 并存仍拦)
        assertThat(expired(1, SENTINEL, SENTINEL, SENTINEL, SENTINEL, yesterday)).isTrue();
        assertThat(expired(1, OaTime.today().plusDays(3), yesterday,
                null, null, null)).isTrue();
    }

    @Test
    void corpReadsLegalIdExpiryNotPersonIdExpiry() {
        LocalDate yesterday = OaTime.today().minusDays(1);
        LocalDate tomorrow = OaTime.today().plusDays(1);
        // 并轨核心: 企业档只认 legal_id_expiry —— person_id_expiry (退役列) 过期不再拦
        assertThat(expired(1, null, tomorrow, yesterday, null, null)).isFalse();
        assertThat(expired(1, null, yesterday, tomorrow, null, null)).isTrue();
        // legal_id_expiry 未维护 (V185 前的存量形状) = 不拦, 与「未维护 ≠ 过期」口径一致
        assertThat(expired(1, null, null, yesterday, null, null)).isFalse();
    }

    @Test
    void personalTypeIgnoresLicenseButNotOtherSources() {
        LocalDate yesterday = OaTime.today().minusDays(1);
        assertThat(expired(2, yesterday, null, null, null, null)).isFalse();
        assertThat(expired(1, yesterday, null, null, null, null)).isTrue();
        // 个人档证件行仍读 person_id_expiry; legal_id_expiry 与执照都不参与
        assertThat(expired(2, yesterday, yesterday, yesterday, null, null)).isTrue();
        assertThat(expired(2, yesterday, yesterday, null, null, null)).isFalse();
    }
}

package com.jc.oa;

import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.code.NextCodeContributor;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleUrgeLogMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 服务端发号端点集成测试 (OPT-B2) —— 真 HTTP + Session Cookie (照 SystemApiTestSupport 底座)。
 *
 * <p>钉三件事：① 端点要登录 (permitAll 清单不动，靠 anyRequest().authenticated())；
 * ② 四个入册域都给得出形状正确的号、未知域与缺 period 折成 envelope 错误码；
 * ③ <b>预览号与写路径号同值</b> —— 端点走的是 SA-/UG-/AR-/发票号 那四个函数本人，
 * 不是第二套规则 (双真相是本行明示要消灭的东西)。</p>
 */
class NextCodeTest extends SystemApiTestSupport {

    @Autowired
    List<NextCodeContributor> contributors;
    @Autowired
    SettleApplyMapper applyMapper;
    @Autowired
    SettleUrgeLogMapper urgeMapper;
    @Autowired
    FinReceivableMapper receivableMapper;
    @Autowired
    FinInvoiceMapper invoiceMapper;

    @Test
    void requiresSession() {
        ResponseEntity<String> anon = rest.getForEntity("/api/next-code?domain=settleUrge", String.class);
        assertThat(anon.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(anon.getBody()).contains("AUTH-401");
    }

    @Test
    void allFourDomainsResolve() {
        String cookie = loginCookie();
        assertThat(get(cookie, "/api/next-code?domain=settleUrge").path("code").asText()).isEqualTo("OK");
        assertThat(get(cookie, "/api/next-code?domain=invoice").path("data").path("code").asText())
                .startsWith("25********");
        assertThat(get(cookie, "/api/next-code?domain=ar").path("data").path("code").asText())
                .startsWith("AR-" + DateTimeFormatter.ofPattern("yyMM").format(LocalDate.now()) + "-");
        assertThat(get(cookie, "/api/next-code?domain=settleApply&period=2026-09").path("data").path("code").asText())
                .startsWith("SA-2609-");
        // 入册域清单 = 两个 contributor 各自声明的并集，防有人加了域没加断言
        assertThat(domains()).containsExactlyInAnyOrder("settleApply", "settleUrge", "ar", "invoice");
    }

    @Test
    void previewEqualsWritePathAllocation() {
        String cookie = loginCookie();
        assertThat(get(cookie, "/api/next-code?domain=settleApply&period=2026-09")
                .path("data").path("code").asText())
                .isEqualTo(SettleMapping.nextApplyCode(applyMapper, "2026-09"));
        assertThat(get(cookie, "/api/next-code?domain=settleUrge").path("data").path("code").asText())
                .isEqualTo(SettleMapping.nextUrgeCode(urgeMapper));
        assertThat(get(cookie, "/api/next-code?domain=ar").path("data").path("code").asText())
                .isEqualTo(ArMapping.nextArCode(receivableMapper, LocalDate.now()));
        assertThat(get(cookie, "/api/next-code?domain=invoice").path("data").path("code").asText())
                .isEqualTo(ArMapping.nextInvoiceNo(invoiceMapper));
    }

    @Test
    void rejectsUnknownDomainAndMissingPeriod() {
        String cookie = loginCookie();
        assertThat(get(cookie, "/api/next-code?domain=ghost").path("code").asText()).isEqualTo("COMMON-0004");
        assertThat(get(cookie, "/api/next-code?domain=ghost").path("message").asText())
                .contains("未知发号域: ghost");
        // 按月发号的域不给期间 → 报错，不给 "SA--001" 这种残号
        assertThat(get(cookie, "/api/next-code?domain=settleApply").path("code").asText())
                .isEqualTo("STL-0010");
        assertThat(get(cookie, "/api/next-code?domain=settleApply").path("message").asText())
                .contains("需要 period");
    }

    /** GET 带会话，返回 envelope 的整个 JSON 节点 (业务失败也恒 200) */
    private JsonNode get(String cookie, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return node(resp.getBody());
    }

    /** 端点侧的 domain 清单 (从 Spring 注入的 contributor 反查) */
    private List<String> domains() {
        return contributors.stream().flatMap(c -> c.domains().stream()).toList();
    }
}

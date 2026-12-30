package com.jc.oa;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 框架层 web 错误契约 (OPT-B6): 405 方法错配回 HTTP 405 + 专用码 COMMON-0003,
 * 不再借用 NOT_FOUND —— 旧实现状态与信封码互相矛盾 (405 + 「资源不存在」)。
 */
public class CommonWebContractTest extends OaIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Test
    void methodNotAllowedCarriesDedicatedCode() {
        // /api/ping 是 permitAll 路径, 无会话即可穿过安全链到路由层触发 405
        ResponseEntity<String> resp = rest.exchange("/api/ping", HttpMethod.POST,
                new HttpEntity<>(null), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(405);
        assertThat(resp.getBody()).contains("\"code\":\"COMMON-0003\"")
                .contains("请求方法不支持");
    }
}

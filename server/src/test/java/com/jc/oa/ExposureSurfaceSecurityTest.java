package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.security.SecurityConstants;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;

/**
 * 暴露面收口与配置卫生集成测试 (工单 01):
 * 验证 /test-only/** 已移除匿名放行, 非 dev profile 下 OpenAPI/Swagger 不再匿名放行,
 * 以及 dev/staging 配置口径。
 */
@Tag("data-safety")
class ExposureSurfaceSecurityTest extends OaIntegrationTest {

    @Test
    void anonymousAccessToTestOnlyIsRejectedAndDocsDisabledInTestContext() {
        ResponseEntity<String> testOnlyResp = rest.getForEntity("/test-only/ping", String.class);
        assertThat(testOnlyResp.getStatusCode().value())
                .as("anonymous GET /test-only/ping must be rejected")
                .isEqualTo(401);

        for (String path : new String[] {
                "/v3/api-docs",
                "/swagger-ui/index.html",
                "/swagger-ui.html"}) {
            ResponseEntity<String> resp = rest.getForEntity(path, String.class);
            assertThat(resp.getStatusCode().value())
                    .as("GET %s must not be exposed (401 or 404)", path)
                    .isIn(401, 404);
        }
    }

    @Test
    void permitPathsExcludesTestOnlyAndDocs() {
        assertThat(SecurityConstants.PERMIT_PATHS)
                .doesNotContain(
                        "/test-only/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html");
        assertThat(SecurityConstants.DEV_DOC_PATHS)
                .containsExactlyInAnyOrder(
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html");
    }

    @Test
    void profileConfigsEnforceSpringdocAndDbPasswordHygiene() throws IOException {
        String baseYml = new ClassPathResource("application.yml")
                .getContentAsString(StandardCharsets.UTF_8);
        String devYml = new ClassPathResource("application-dev.yml")
                .getContentAsString(StandardCharsets.UTF_8);
        String stagingYml = new ClassPathResource("application-staging.yml")
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(baseYml).doesNotContain("mapper-locations:");
        assertThat(devYml).contains("password: ${OA_DB_PASSWORD}");
        assertThat(devYml).doesNotContain("password: ${OA_DB_PASSWORD:");
        assertThat(devYml).contains("enabled: true");
        assertThat(stagingYml).contains("api-docs:");
        assertThat(stagingYml).contains("swagger-ui:");
        assertThat(stagingYml).contains("enabled: false");
    }
}

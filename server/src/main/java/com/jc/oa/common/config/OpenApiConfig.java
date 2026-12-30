package com.jc.oa.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * springdoc 契约源配置 — /v3/api-docs 供 openapi-typescript 生成前端请求层类型
 * (技术栈规范 §4.1-1: 后端 springdoc 为唯一契约源, 前端禁手写接口类型)。
 * Long 契约映射为 string: 与 §11.1 "主键 bigint → JSON 字符串" 的运行时序列化保持一致,
 * 否则前端生成类型是 number 而实际收到 string (契约撒谎, 编译期拦截失效)。
 * 标题/描述/版本走 oa.* 自有配置 (OaProps 单源, application.yml 可覆写)。
 */
@Configuration
public class OpenApiConfig {

    static {
        SpringDocUtils.getConfig().replaceWithClass(Long.class, String.class);
        SpringDocUtils.getConfig().replaceWithClass(Long.TYPE, String.class);
    }

    private final OaProps props;

    public OpenApiConfig(OaProps props) {
        this.props = props;
    }

    @Bean
    public OpenAPI oaOpenApi() {
        return new OpenAPI().info(new Info()
                .title(props.apiTitle())
                .version(props.apiVersion())
                .description(props.apiDescription()));
    }
}

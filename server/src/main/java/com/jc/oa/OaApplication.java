package com.jc.oa;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 嘉创 OA 自研服务端入口。
 * 包树与逐层约定见 requirements/工程细化-v1.md §1; 技术红线见 openspec/project.md。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class OaApplication {

    public static void main(String[] args) {
        SpringApplication.run(OaApplication.class, args);
    }
}

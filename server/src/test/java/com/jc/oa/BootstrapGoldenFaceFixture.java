package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.Map;

/** 六面 golden 夹具统一契约 (仅测试支持接口, 不参与 Spring 上下文配置)。 */
interface BootstrapGoldenFaceFixture {

    String label();

    Path goldenDir();

    String password();

    Map<String, String> accounts();

    void seed(BootstrapGoldenFaceTest test);

    JsonNode slice(BootstrapGoldenFaceTest test, String cookie) throws Exception;
}

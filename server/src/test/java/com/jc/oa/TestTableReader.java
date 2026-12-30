package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 域读测试取数器 (B1a 双轨切换器, B9b 聚合壳退役后退化为端点轨唯一轨):
 * {@code *TestSupport} 域读取数一律 GET /api/&lt;key&gt; 取 {@code $.data.rows} (整键不发 = null,
 * 与聚合缺键同判); 端点 HTTP 层形状由各域 wiring 测试钉。
 */
public final class TestTableReader {

    private TestTableReader() {
    }

    /** 读端点按键取行: GET /api/&lt;key&gt; 的 {@code $.data.rows}; rows=null = 整键不发 */
    public static Object rows(TestRestTemplate rest, HttpHeaders cookieHeader, String key) {
        return read(rest, cookieHeader, key).get("rows");
    }

    /** 读端点原始报文 (ProjectTestSupport/SupplierTestSupport 的 JSON 线上证据轨: number/null 形状) */
    public static String raw(TestRestTemplate rest, HttpHeaders cookieHeader, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 端点响应 $.data 节点 ({rows, hiddenColumns}) */
    private static Map<String, Object> read(TestRestTemplate rest, HttpHeaders cookieHeader, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return JsonPath.parse(resp.getBody()).read("$.data");
    }
}

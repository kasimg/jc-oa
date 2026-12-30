package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 消息域读端点 HTTP 级测试 (B8b, 照 B8a 样板三件套): GET /api/messages —— 壳形状 + 行 9 键钉 +
 * serverFiltered 收件人隔离语义 + 端点≡聚合行集对拍 (id Long→string 有意差异不对拍逐字节,
 * B8a repairs 先例, 以行数/title 集代拍)。
 */
public class MsgDomainReadEndpointTest extends MsgTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void endpointRowsMatchAggregateAndReceiverFiltering() {
        long smokeUid = userIdOf(SMOKE_USER);
        long peerUid = userIdOf(PEER_USER);
        insertMessage(9101L, smokeUid, "读端点·公告一", "2026-10-18 08:00:00");
        insertMessage(9102L, smokeUid, "读端点·公告二", "2026-10-18 09:00:00");
        insertMessage(9103L, peerUid, "读端点·别人的消息", "2026-10-18 10:00:00");
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/messages", cookie)).read("$.data.rows");
        // serverFiltered: 只见收件人=当前会话人的行 (created_at DESC: 9102 在前)
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("title", "读端点·公告二");
        assertThat(rows.get(1)).containsEntry("title", "读端点·公告一");
        // 行 9 键契约形状; id Long 全局 mapper 转 string (聚合桥 number 有意差异不对拍)
        assertThat(rows.get(0)).containsOnlyKeys("id", "type", "title", "body", "link", "to", "at", "createdAt", "read");
        assertThat(rows.get(0).get("id")).asInstanceOf(InstanceOfAssertFactories.STRING)
                .isEqualTo("9102");
        // B9b 登记: 原「端点≡聚合行数/title 代拍」段随聚合壳退役删除 (聚合桥 id number 与
        // 端点 string 的有意差异也不再需要不对拍说明), 行形状/行数钉由上方两格承载
        // 壳另一半: hiddenColumns 在场 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/messages", cookie), "$.data.hiddenColumns"))
                .isNotNull();
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}

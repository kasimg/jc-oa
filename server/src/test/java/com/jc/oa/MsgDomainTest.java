package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * msg 读+写契约测试 (D-msg, 契约 message.md §1/§2) —— bootstrap messages 单键
 * (登录人视角, 空表出 [] 照原站抓包 0 行) + publish 全员广播 (标题必填 MSG-0001,
 * inserted = 启用账号数, 每人一行) + read 单条已读 (L08, {updated} 幂等, 他人/不存在 MSG-0002)
 * + read-all 幂等置读 {updated} + 账号视角隔离 + 排序 created_at DESC, id DESC。
 * 真 HTTP + Session Cookie 零 MockMvc。
 */
public class MsgDomainTest extends MsgTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void emptyBootstrapServesEmptyKey() {
        // 原站抓包 messages=0 行; 空表键仍要出 (tables.messages = [])
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(rows).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishValidatesTitleAndBroadcastsRowPerActiveAccount() {
        // MSG-0001 标题必填 (envelope code, HTTP 200)
        ResponseEntity<String> bad = post("/api/msg/publish", Map.of("title", "", "body", "x"), cookie);
        assertThat(bad.getBody()).contains("\"code\":\"MSG-0001\"").contains("公告标题为必填");

        ResponseEntity<String> ok = post("/api/msg/publish",
                Map.of("title", "9 月全员大会通知", "body", "周五 15:00 一楼会议室"), cookie);
        assertThat(ok.getBody()).contains("\"code\":\"OK\"");
        Number inserted = JsonPath.parse(ok.getBody()).read("$.data.inserted");
        assertThat(inserted.intValue()).isEqualTo(activeUserCount());

        // 发布人视角: 一行, notify() 构造器键集逐键 (契约 §1)
        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(mine).hasSize(1);
        Map<String, Object> row = mine.get(0);
        assertThat(row.get("type")).isEqualTo("notice_broadcast");
        assertThat(row.get("title")).isEqualTo("9 月全员大会通知");
        assertThat(row.get("body")).isEqualTo("周五 15:00 一楼会议室");
        assertThat((List<Object>) row.get("to")).containsExactly("msg_smoke");
        assertThat(row.get("at")).isEqualTo("刚刚");
        assertThat(String.valueOf(row.get("createdAt"))).contains("T");
        assertThat(row.get("read")).isEqualTo(false);

        // 他人视角: 全员广播各得一行, to 落各自 username (§5-B3)
        List<Map<String, Object>> peers = (List<Map<String, Object>>) rows(peerCookie, "messages");
        assertThat(peers).hasSize(1);
        assertThat((List<Object>) peers.get(0).get("to")).containsExactly("msg_peer");

        // body 可空 → 读侧归 "" (A10)
        post("/api/msg/publish", Map.of("title", "仅标题公告"), cookie);
        List<Map<String, Object>> after = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(after).hasSize(2);
        assertThat(after.stream().filter(r -> "仅标题公告".equals(r.get("title"))).findFirst().orElseThrow())
                .containsEntry("body", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void readOneMarksSingleRowAndIsIdempotent() {
        // L08: 单条已读 (契约 §2) —— publish 两条, 只置其中一条
        post("/api/msg/publish", Map.of("title", "单条已读一", "body", "x"), cookie);
        post("/api/msg/publish", Map.of("title", "单条已读二", "body", "y"), cookie);
        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(mine).hasSize(2);
        Map<String, Object> target = mine.get(0); // created_at DESC: 后发的在前
        assertThat(target.get("read")).isEqualTo(false);

        ResponseEntity<String> ok = post("/api/msg/read", Map.of("id", target.get("id")), cookie);
        assertThat(JsonPath.parse(ok.getBody()).<Number>read("$.data.updated").intValue()).isEqualTo(1);

        // bootstrap 重读: 目标行 read=true, 另一行未读 (只动这一行)
        List<Map<String, Object>> after = (List<Map<String, Object>>) rows(cookie, "messages");
        Map<String, Object> readRow = after.stream()
                .filter(r -> r.get("id").equals(target.get("id"))).findFirst().orElseThrow();
        Map<String, Object> otherRow = after.stream()
                .filter(r -> !r.get("id").equals(target.get("id"))).findFirst().orElseThrow();
        assertThat(readRow.get("read")).isEqualTo(true);
        assertThat(otherRow.get("read")).isEqualTo(false);

        // 幂等: 已读行再点 updated=0
        ResponseEntity<String> again = post("/api/msg/read", Map.of("id", target.get("id")), cookie);
        assertThat(JsonPath.parse(again.getBody()).<Number>read("$.data.updated").intValue()).isZero();

        // 他人视角不受影响
        List<Map<String, Object>> peers = (List<Map<String, Object>>) rows(peerCookie, "messages");
        assertThat(peers).allSatisfy(r -> assertThat(r.get("read")).isEqualTo(false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void readOneRejectsForeignMissingAndBlank() {
        // 不存在的 id
        ResponseEntity<String> missing = post("/api/msg/read", Map.of("id", 424242), cookie);
        assertThat(missing.getBody()).contains("\"code\":\"MSG-0002\"").contains("消息不存在");

        // 别人的消息 (直插只发给 peer 的行): 视角隔离下对当前人「不存在」, 不泄露他人行
        LocalDateTime at = LocalDateTime.now().minusDays(3)
                .truncatedTo(ChronoUnit.SECONDS);
        insertMessage(9101, userIdOf("msg_peer"), "只发给对端的行",
                at.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        ResponseEntity<String> foreign = post("/api/msg/read", Map.of("id", 9101), cookie);
        assertThat(foreign.getBody()).contains("\"code\":\"MSG-0002\"");

        // 入参缺 id / peer 自己读自己的行不受上面影响 (正常置读)
        ResponseEntity<String> blank = post("/api/msg/read", Map.of(), cookie);
        assertThat(blank.getBody()).contains("\"code\":\"MSG-0002\"");
        ResponseEntity<String> self = post("/api/msg/read", Map.of("id", 9101), peerCookie);
        assertThat(JsonPath.parse(self.getBody()).<Number>read("$.data.updated").intValue()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void readAllMarksReadAndIsIdempotent() {
        post("/api/msg/publish", Map.of("title", "待读公告", "body", "x"), cookie);
        post("/api/msg/publish", Map.of("title", "待读公告二", "body", "y"), cookie);

        ResponseEntity<String> first = post("/api/msg/read-all", Map.of(), cookie);
        Number updated = JsonPath.parse(first.getBody()).read("$.data.updated");
        assertThat(updated.intValue()).isEqualTo(2);
        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(mine).allSatisfy(r -> assertThat(r.get("read")).isEqualTo(true));

        // 幂等: 全读后再点 updated=0 (契约 §2)
        ResponseEntity<String> again = post("/api/msg/read-all", Map.of(), cookie);
        assertThat(JsonPath.parse(again.getBody()).<Number>read("$.data.updated").intValue()).isZero();

        // 他人未读不受影响 (视角隔离)
        List<Map<String, Object>> peers = (List<Map<String, Object>>) rows(peerCookie, "messages");
        assertThat(peers).allSatisfy(r -> assertThat(r.get("read")).isEqualTo(false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void receiverIsolationKeepsForeignRowsInvisible() {
        // 直插一条只发给 peer 的历史消息 (9100 段显式 id);
        // 时刻相对今天回拨 3 天 —— 恒落「N 天前」窗口 (<30 天), 写死日期会在月界漂移
        // (2026-10-01 实证: 09-01 恰满 30 天, 渲染落回绝对日期, 用例假红)
        LocalDateTime at = LocalDateTime.now().minusDays(3)
                .truncatedTo(ChronoUnit.SECONDS);
        insertMessage(9101, userIdOf("msg_peer"), "只发给对端的行",
                at.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(mine).isEmpty();

        List<Map<String, Object>> peers = (List<Map<String, Object>>) rows(peerCookie, "messages");
        assertThat(peers).hasSize(1);
        // 历史行 at 现算落「天前」段 (契约 §5-B2; 正则防跨天 flaky); createdAt ISO 逐字
        // (ISO_LOCAL_DATE_TIME 恒写秒, 对齐 Jackson 序列化; at.toString() 秒=0 时省略会假红)
        assertThat(String.valueOf(peers.get(0).get("at"))).matches("\\d+ 天前");
        assertThat(peers.get(0).get("createdAt"))
                .isEqualTo(at.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        assertThat(peers.get(0).get("read")).isEqualTo(false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void messagesSortCreatedAtDescThenIdDesc() {
        insertMessage(9101, userIdOf("msg_smoke"), "早的", "2026-09-01 09:00:00");
        insertMessage(9102, userIdOf("msg_smoke"), "晚的", "2026-09-20 18:00:00");
        insertMessage(9103, userIdOf("msg_smoke"), "同刻后插", "2026-09-20 18:00:00");

        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        // created_at DESC, id DESC (rewrite BR-MSG-11): 同刻两行 id 大者在前
        assertThat(mine).extracting(r -> r.get("title"))
                .containsExactly("同刻后插", "晚的", "早的");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "两并发 readOne 同一未读消息, 1, /api/msg/read, /api/msg/read",
        "readAll 与 readOne 并发, 3, /api/msg/read-all, /api/msg/read"})
    @SuppressWarnings("unchecked")
    void concurrentReadKeepsOneStatusRowPerMessage(String name, int publishes,
            String pathA, String pathB) throws Exception {
        // 缺陷 3: 「查-无则 insert-有则 update」并发下两请求都看不到行 → 双 insert 撞 uk_sys_message_status
        for (int i = 0; i < publishes; i++) {
            post("/api/msg/publish", Map.of("title", String.format("并发已读 %d", i), "body", "x"), cookie);
        }
        List<Map<String, Object>> mine = (List<Map<String, Object>>) rows(cookie, "messages");
        assertThat(mine).hasSize(publishes);
        long mid = idOf(mine.get(0));

        List<ResponseEntity<String>> responses = sendConcurrently(
                pathA, readBody(pathA, mid), pathB, readBody(pathB, mid));
        responses.forEach(r -> {
            assertThat(r.getStatusCode().value()).isEqualTo(200);
            assertThat(r.getBody()).contains("\"code\":\"OK\"");
        });

        // 唯一性不变量: 每条消息恰 1 行且已置读 (竞态双方按 affected rows 各报本次置读, 具体归属不定)
        Long userId = userIdOf(SMOKE_USER);
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_message_status where user_id = ?", Integer.class, userId))
                .isEqualTo(publishes);
        assertThat(jdbc.queryForObject(
                "select count(distinct message_id) from sys_message_status where user_id = ?",
                Integer.class, userId)).isEqualTo(publishes);
        assertThat(jdbc.queryForObject("""
                select count(*) from sys_message_status
                where user_id = ? and read_at is not null and deleted = false
                """, Integer.class, userId)).isEqualTo(publishes);
    }

    /** 端点请求体 (单条已读带 id, 全部已读空体) */
    private static Map<String, Object> readBody(String path, long messageId) {
        return "/api/msg/read".equals(path) ? Map.of("id", messageId) : Map.of();
    }

    /** 行 id (bootstrap 行 id 走 Jackson Long→字符串, 契约对外就是字符串) */
    private static long idOf(Map<String, Object> row) {
        return Long.parseLong(String.valueOf(row.get("id")));
    }

    /** 两请求对齐起跑线并发发出 (缺陷 3 真并发; latch 打开后两线程同时 exchange) */
    private List<ResponseEntity<String>> sendConcurrently(String pathA, Map<String, Object> bodyA,
            String pathB, Map<String, Object> bodyB) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<ResponseEntity<String>>> tasks = List.of(
                    () -> {
                        start.await();
                        return exchange(pathA, bodyA);
                    },
                    () -> {
                        start.await();
                        return exchange(pathB, bodyB);
                    });
            List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
            for (Callable<ResponseEntity<String>> task : tasks) {
                futures.add(pool.submit(task));
            }
            start.countDown();
            List<ResponseEntity<String>> out = new ArrayList<>();
            for (Future<ResponseEntity<String>> future : futures) {
                out.add(future.get(30, TimeUnit.SECONDS));
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private ResponseEntity<String> exchange(String url, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> post(String url, Map<String, Object> body, String sessionCookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, sessionCookie);
        return rest.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}

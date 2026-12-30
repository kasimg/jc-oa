package com.jc.oa.common.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * OaJsonb 单测 (方法词表刀1 T1): 严格口径证据 (未知字段必抛) + round-trip + 空值回可变空集
 * (settle payNoteLogs 追加链直接 items.add, 回不可变空集即炸)。
 */
class OaJsonbTest {

    /** 具名条目样型 (readList(json,type) 的 record 反序列化路径) */
    record Item(String name, long size) {
    }

    @Test
    void writeReadRoundTripKeepsJsonNumber() {
        Map<String, Object> data = Map.of("budget", 3000, "name", "项目甲");
        String json = OaJsonb.write(data);
        assertTrue(json.contains("3000"), "JSON number 不得变字符串: " + json);
        Map<String, Object> back = OaJsonb.readMap(json);
        assertEquals(3000, back.get("budget"));
        assertEquals("项目甲", back.get("name"));
    }

    @Test
    void unknownFieldIsRejectedStrictly() throws Exception {
        // 严格口径: 不配 FAIL_ON_UNKNOWN_PROPERTIES=false, 未知字段在 record 反序列化端即抛
        // (readValue 直抛 UnrecognizedPropertyException; convertValue 路径包成 IllegalArgument)
        String itemJson = OaJsonb.write(new Item("x", 1L)).replace("}", ",\"ghost\":1}");
        assertThrows(UnrecognizedPropertyException.class,
                () -> OaJsonb.mapper().readValue(itemJson, Item.class));
        String arrayJson = OaJsonb.write(List.of(new Item("x", 1L))).replace("}", ",\"ghost\":1}");
        assertThrows(IllegalArgumentException.class, () -> OaJsonb.readList(arrayJson, Item.class));
    }

    @Test
    void typedReadListRoundTrip() {
        String json = OaJsonb.write(List.of(new Item("发票", 284160L)));
        List<Item> back = OaJsonb.readList(json, Item.class);
        assertEquals(1, back.size());
        assertEquals("发票", back.get(0).name());
        assertEquals(284160L, back.get(0).size());
    }

    @Test
    void blankReturnsMutableEmptyCollections() {
        // settle payNoteLogs 追加链直接 items.add —— 回不可变空集即炸, 这里逐型验证可变
        OaJsonb.readList("  ").add(Map.of("at", "t"));
        OaJsonb.readStrList(null).add("x");
        OaJsonb.readMap("").put("k", "v");
    }

    @Test
    void brokenJsonThrowsNotSwallowed() {
        assertThrows(IllegalStateException.class, () -> OaJsonb.readList("{not-json"));
        assertThrows(IllegalStateException.class, () -> OaJsonb.readMap("[1,2"));
        assertThrows(IllegalStateException.class, () -> OaJsonb.readStrList("{]"));
    }

    @Test
    void jsonNullLiteralDegradesToEmptyCollections() {
        // jsonb 列的 'null' 字面量读出为四字符 "null", readValue 返回 null 引用 —— 不得漏成 NPE (合同链 500 回归)
        assertTrue(OaJsonb.readList("null").isEmpty());
        assertTrue(OaJsonb.readAnyList("null").isEmpty());
        assertTrue(OaJsonb.readStrList("null").isEmpty());
        assertTrue(OaJsonb.readMap("null").isEmpty());
    }

    @Test
    void anyListKeepsScalarEntries() {
        // readAnyList: 标量与对象混存的历史列 (tags/alloc 族), 元素类型不得被 Map 收窄挤掉
        String json = OaJsonb.write(List.of("tag-a", Map.of("projectId", 7), 3));
        List<Object> back = OaJsonb.readAnyList(json);
        assertEquals(3, back.size());
        assertEquals("tag-a", back.get(0));
        assertEquals(Map.of("projectId", 7), back.get(1));
        assertEquals(3, back.get(2));
        assertThrows(IllegalStateException.class, () -> OaJsonb.readAnyList("{not-json"));
    }

    @Test
    void toMapKeepsDeclaredKeyOrder() {
        Map<String, Object> out = OaJsonb.toMap(new Item("a", 1L));
        assertEquals(List.of("name", "size"), out.keySet().stream().toList());
    }
}

package com.jc.oa.permission;

import com.jc.oa.common.permission.RowIdView;
import com.jc.oa.common.permission.ScopeRules;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L22 supplier/self 行级白名单的纯函数单测 (SRC Rbac.java:429-443 的本仓落形):
 * 白名单键行内归属逐键裁、messages/DICT/workflows 原样、白名单外整键不发 (null, 不是空数组)。
 * 整合进收窄链的格子在 {@code BootstrapNarrowerTest}, 真库腿在 {@code SupplierSelfNarrowIntegrationTest}。
 */
@Tag("data-safety")
class SupplierSelfScopeTest {

    private static final String SID = "S-0007";

    @Test
    @DisplayName("projects: parties 任一 sup 命中才发 (parties 由 prj_pricing.supplier_id 实查分组)")
    void projectsFilterByParties() {
        Map<String, Object> hit = Map.of("id", "D101", "parties",
                List.of(Map.of("sup", "S-0002"), Map.of("sup", "S-0007")));
        Map<String, Object> miss = Map.of("id", "D105", "parties", List.of(Map.of("sup", "S-0002")));
        Map<String, Object> noParties = Map.of("id", "D108");
        assertThat(ids(ScopeRules.selfNarrowed("projects", List.of(hit, miss, noParties), SID)))
                .containsExactly("D101");
    }

    @Test
    @DisplayName("suppliers/settleApplies/settleBills: 行内 id/sup == 档案编号")
    void identityAndSettleKeysFilterByRowOwnership() {
        assertThat(ids(ScopeRules.selfNarrowed("suppliers",
                List.of(Map.of("id", "S-0007"), Map.of("id", "S-0012")), SID)))
                .containsExactly("S-0007");
        for (String key : List.of("settleApplies", "settleBills")) {
            assertThat(ids(ScopeRules.selfNarrowed(key,
                    List.of(Map.of("id", "A1", "sup", "S-0007"),
                            Map.of("id", "A2", "sup", "S-0002"),
                            Map.of("id", "A3")), SID)))
                    .containsExactly("A1");
        }
    }

    @Test
    @DisplayName("urgeLogs: 供应商整键不发 (2026-12-22 权限读面收口: SELF_PASS_KEYS/selfNarrowed 均移出)")
    void urgeLogsIsOmittedEntirely() {
        assertThat(ScopeRules.SELF_PASS_KEYS).doesNotContain("urgeLogs");
        assertThat(ScopeRules.selfNarrowed("urgeLogs",
                List.of(Map.of("id", "U1", "pm", "S-0007"),
                        Map.of("id", "U2", "pm", "白慧娟"),
                        Map.of("id", "U3")), SID)).isNull();
    }

    @Test
    @DisplayName("messages/DICT 原样 (引用相等); 白名单外键一律 null 整键不发")
    void passThroughKeysVerbatimAndOthersOmitted() {
        List<Map<String, Object>> rows = List.of(Map.of("id", "M1"));
        assertThat(ScopeRules.selfNarrowed("messages", rows, SID)).isSameAs(rows);
        assertThat(ScopeRules.selfNarrowed("DICT", rows, SID)).isSameAs(rows);
        for (String key : List.of("coAccounts", "bankFlows", "expTree", "costHook", "customers",
                "config", "channels")) {
            assertThat(ScopeRules.selfNarrowed(key, rows, SID))
                    .as(key).isNull();
        }
    }

    @Test
    @DisplayName("sidCode 空串: 全部行谓词恒不命中, 白名单键也发空集 (安全侧); 非列表形状原样")
    void blankSidCodeIsSafeSide() {
        assertThat(ids(ScopeRules.selfNarrowed("suppliers",
                List.of(Map.of("id", "S-0007")), ""))).isEmpty();
        assertThat(ScopeRules.selfNarrowed("suppliers", "不是列表的脏值", SID))
                .isEqualTo("不是列表的脏值");
    }

    @Test
    @DisplayName("suppliers 记录形行 (FA2 面 1 直出): id 走 RowIdView 自报, 归属裁与 Map 行同判")
    void recordRowsFilterByRowIdView() {
        assertThat(rowsOf(ScopeRules.selfNarrowed("suppliers",
                List.of(new StubRow("S-0007"), new StubRow("S-0012")), SID)))
                .extracting(StubRow::rowId)
                .containsExactly("S-0007");
        // 两不沾形状 (无 Map 无 RowIdView) 恒不命中 —— 静默放行即越权侧门
        assertThat(rowsOf(ScopeRules.selfNarrowed("suppliers",
                List.of(new Object(), "S-0007"), SID))).isEmpty();
    }

    /** 记录形行替身 (生产形 = SupplierRowView implements RowIdView) */
    private record StubRow(String id) implements RowIdView {
        @Override
        public Object rowId() {
            return id;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<StubRow> rowsOf(Object narrowed) {
        return (List<StubRow>) narrowed;
    }

    @Test
    @DisplayName("SELF_PASS_KEYS 词表与 switch 分支一致 (加键漏分支在这里先红)")
    void whitelistVocabularyMatchesSwitch() {
        for (String key : ScopeRules.SELF_PASS_KEYS) {
            assertThat(ScopeRules.selfNarrowed(key, List.of(), SID))
                    .as(key).isNotNull();
        }
    }

    private static List<String> ids(Object narrowed) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) narrowed;
        return rows.stream().map(r -> String.valueOf(r.get("id"))).toList();
    }
}

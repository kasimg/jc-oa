package com.jc.oa;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 会计科目只读端点集成测试 (队列 L19, docs/launch/TASKS.md L19) ——
 * GET /api/acct/subjects, 真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>V35 种子随 migration 落库且 FinTestSupport 的 @BeforeEach 清表清单不含 acct 两表,
 * 故各用例直接吃 63/26 种子。断言四组: 行数与形状、leaf 服务端推导 (与前端 acctLeafCodes 同判据)、映射与
 * exp_node 活表双向一致 (端点出口版)、映射借贷码解析到 subjects。</p>
 */
public class AcctSubjectsReadTest extends FinTestSupport {

    @Test
    void subjectsEndpointReturnsSeedRowsAndShape() {
        String json = getJson("/api/acct/subjects");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.subjects", List.class)).hasSize(63);
        assertThat(read(json, "$.data.expMaps", List.class)).hasSize(26);

        // 首行形状: 键序照 record 组件序 (code/name/cat/dir/leaf/aux/note), 表序 = V35 种子序
        assertThat(read(json, "$.data.subjects[0].code", String.class)).isEqualTo("1001");
        assertThat(read(json, "$.data.subjects[0].name", String.class)).isEqualTo("库存现金");
        assertThat(read(json, "$.data.subjects[0].aux", List.class)).isEmpty();

        // 1002 银行存款: aux 数组出、note 出 (aux '/' 连接 → 数组)
        assertThat(read(json, "$.data.subjects[1].code", String.class)).isEqualTo("1002");
        assertThat(read(json, "$.data.subjects[1].aux", List.class)).containsExactly("账户");
        assertThat((String) read(json, "$.data.subjects[1].note", String.class))
                .contains("明细按公司账户展开");
    }

    /** leaf 是服务端推导值: 汇总 9 条 (1221/2211/2221/2241/5001/5401/6601/6602/6603) 其余 54 条明细 */
    @Test
    @SuppressWarnings("unchecked")
    void leafIsDerivedFromCodeTreeNotSeed() {
        String json = getJson("/api/acct/subjects");
        List<Map<String, Object>> subjects =
                (List<Map<String, Object>>) (List<?>) read(json, "$.data.subjects", List.class);
        List<String> nonLeaf = subjects.stream()
                .filter(s -> Boolean.FALSE.equals(s.get("leaf")))
                .map(s -> (String) s.get("code")).toList();
        assertThat(nonLeaf).containsExactly("1221", "2211", "2221", "2241", "5001", "5401",
                "6601", "6602", "6603");
        // 明细数 = 63 - 9
        assertThat(subjects.stream().filter(s -> Boolean.TRUE.equals(s.get("leaf")))).hasSize(54);
    }

    /** 映射 26 节点与 exp_node 活表双向一致 (端点出口版) */
    @Test
    @SuppressWarnings("unchecked")
    void expMapNodesMatchExpNodeCodesBothDirectionsViaEndpoint() {
        String json = getJson("/api/acct/subjects");
        List<Map<String, Object>> subjects =
                (List<Map<String, Object>>) (List<?>) read(json, "$.data.subjects", List.class);
        List<Map<String, Object>> expMaps =
                (List<Map<String, Object>>) (List<?>) read(json, "$.data.expMaps", List.class);
        Set<String> nodes = new HashSet<>(expMaps.stream().map(m -> (String) m.get("node")).toList());
        Set<String> expCodes = new HashSet<>(jdbc.queryForList("SELECT code FROM exp_node", String.class));
        assertThat(nodes).isEqualTo(expCodes);

        // 借方码与贷方码 (非空时) 都必须解析到 subjects —— 挂在缺失科目上会让余额算重
        Set<String> subjectCodes = new HashSet<>(subjects.stream().map(s -> (String) s.get("code")).toList());
        for (Map<String, Object> m : expMaps) {
            assertThat(subjectCodes).contains((String) m.get("debit"));
            Object credit = m.get("credit");
            if (credit != null) {
                assertThat(subjectCodes).contains((String) credit);
            }
        }

        // 汇总节点 credit 出 null、E5-1 (唯一高危条目) 形状: note 列 null (warn 由前端种子快照合并)
        Map<String, Object> e1 = expMaps.stream().filter(m -> "E1".equals(m.get("node")))
                .findFirst().orElseThrow();
        assertThat(e1.get("credit")).isNull();
        Map<String, Object> e51 = expMaps.stream().filter(m -> "E5-1".equals(m.get("node")))
                .findFirst().orElseThrow();
        assertThat(e51.get("debit")).isEqualTo("2221.01");
        assertThat(e51.get("credit")).isEqualTo("1002");
        assertThat(e51.get("note")).isNull();
    }
}

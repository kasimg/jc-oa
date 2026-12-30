package com.jc.oa.arch;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * 总纲 4b 续 (2026-11-07 从严刀): hros 子域间禁环 —— 顶层域切片规则把 hros 当一整块, 看不见子包间环。
 * 判定落到「子域有向依赖边」: 去掉冻结回头边后须无环; 冻结边已消失 = 陈旧红 (同 commit 删行)。
 * 不用 FreezingArchRule 的原因: 它按环的完整文本比对, 合法方向新增一个依赖就改变文本而误红
 * (探针实测: personnel→org 合法新依赖被冻结环误伤)。
 */
class HrosCycleTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 冻结的回头边 (2026-11-07 从严刀首跑 3 条, 只减不增): 同日期3 清零 —— hros.org -> hros.personnel
     *  (包E OrgHeadcountQuery 端口翻转)、hros.approval -> hros.attendance (包F consult 端口)、
     *  hros.contract -> hros.personnel (包G 合同词面自持)。清单空 = 终态, hros 子域依赖零豁免无环。 */
    static final Set<String> FROZEN_BACK_EDGES = Set.of();

    @Test
    void hros_subdomains_must_be_free_of_cycles() {
        Map<String, Set<String>> edges = subdomainEdges();
        Set<String> observed = new TreeSet<>();
        edges.forEach((src, targets) -> targets.forEach(dst -> observed.add(src + " -> " + dst)));
        Set<String> stale = new TreeSet<>(FROZEN_BACK_EDGES);
        stale.removeAll(observed);
        assertThat(stale).as("冻结回头边陈旧 (依赖已消失, 同 commit 删行)").isEmpty();
        FROZEN_BACK_EDGES.forEach(edge -> {
            String[] ends = edge.split(" -> ");
            edges.get(ends[0]).remove(ends[1]);
        });
        assertThat(firstCycle(edges)).as("hros 子域依赖成环 (总纲 4b)").isEmpty();
    }

    private Map<String, Set<String>> subdomainEdges() {
        Map<String, Set<String>> edges = new TreeMap<>();
        for (JavaClass clazz : classes) {
            String src = DomainSegments.of(clazz.getPackageName());
            if (src == null || !src.startsWith("hros.")) {
                continue;
            }
            for (Dependency dependency : clazz.getDirectDependenciesFromSelf()) {
                String dst = DomainSegments.of(dependency.getTargetClass().getPackageName());
                if (dst != null && dst.startsWith("hros.") && !dst.equals(src)) {
                    edges.computeIfAbsent(src, key -> new TreeSet<>()).add(dst);
                }
            }
        }
        return edges;
    }

    /** 深度优先找一条环 (节点序列, 首尾相同); 无环返回空表。 */
    private static List<String> firstCycle(Map<String, Set<String>> edges) {
        Set<String> done = new TreeSet<>();
        for (String start : edges.keySet()) {
            List<String> cycle = walk(start, edges, new ArrayList<>(), done);
            if (!cycle.isEmpty()) {
                return cycle;
            }
        }
        return List.of();
    }

    private static List<String> walk(String node, Map<String, Set<String>> edges, List<String> path, Set<String> done) {
        int at = path.indexOf(node);
        if (at >= 0) {
            List<String> cycle = new ArrayList<>(path.subList(at, path.size()));
            cycle.add(node);
            return cycle;
        }
        if (!done.add(node)) {
            return List.of();
        }
        path.add(node);
        for (String next : edges.getOrDefault(node, Set.of())) {
            List<String> cycle = walk(next, edges, path, done);
            if (!cycle.isEmpty()) {
                return cycle;
            }
        }
        path.remove(path.size() - 1);
        return List.of();
    }
}

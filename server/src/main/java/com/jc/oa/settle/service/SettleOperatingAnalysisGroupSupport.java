package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.MonthSlice;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingMetricsSupport.MetricsAcc;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 多维经营分析维度归集 (ticket 08): 项目/客户/行业/负责人按业务发生时归属元数据分组;
 * 发生额按业务发生月归属, 全期预估/期末余额/现金/异常按项目只归入一次 (不逐月重复);
 * 历史未知维度键为空、标签「待核实」并带 pendingVerify 待核实项.
 */
final class SettleOperatingAnalysisGroupSupport {

    private SettleOperatingAnalysisGroupSupport() {
    }

    record GroupRow(String key, String label, String customer, String customerName,
            String customerShort, String industry, String owner, List<String> owners,
            List<String> pendingVerify, boolean needsVerify, String metadataSource,
            OperatingAnalysisMetricsView metrics) {
    }

    static List<GroupRow> rows(List<ProjectFact> facts, String dimension, boolean includeForecast) {
        Map<String, DimGroup> groups = groups(facts, dimension, includeForecast);
        List<GroupRow> out = new ArrayList<>();
        for (DimGroup g : groups.values()) {
            out.add(g.toRow());
        }
        return out;
    }

    static Map<String, OperatingAnalysisMetricsView> metricsMap(List<ProjectFact> facts,
            String dimension, boolean includeForecast) {
        Map<String, OperatingAnalysisMetricsView> out = new LinkedHashMap<>();
        for (GroupRow row : rows(facts, dimension, includeForecast)) {
            out.put(row.key(), row.metrics());
        }
        return out;
    }

    private static Map<String, DimGroup> groups(List<ProjectFact> facts, String dimension,
            boolean includeForecast) {
        Map<String, DimGroup> groups = new LinkedHashMap<>();
        for (ProjectFact fact : facts) {
            if (SettleOperatingConstants.DIM_PROJECT.equals(dimension)) {
                addProjectGroup(groups, fact, includeForecast);
                continue;
            }
            for (MonthSlice slice : fact.slices()) {
                KeyLabel kl = keyLabel(dimension, slice.meta());
                DimGroup g = groups.computeIfAbsent(kl.key(), k -> new DimGroup(dimension, k, kl.label()));
                g.merge(slice.meta());
                g.metrics.addSliceFlow(slice);
            }
            KeyLabel latest = keyLabel(dimension, fact.meta());
            DimGroup g = groups.computeIfAbsent(latest.key(),
                    k -> new DimGroup(dimension, latest.key(), latest.label()));
            g.merge(fact.meta());
            g.metrics.addFactExtras(fact, includeForecast);
        }
        return groups;
    }

    private static void addProjectGroup(Map<String, DimGroup> groups, ProjectFact fact,
            boolean includeForecast) {
        DimGroup g = new DimGroup(SettleOperatingConstants.DIM_PROJECT, fact.proj(),
                fact.projectName());
        g.merge(fact.meta());
        g.projectName = fact.projectName();
        g.metrics = MetricsAcc.fromFact(fact, includeForecast);
        groups.put(fact.proj(), g);
    }

    private record KeyLabel(String key, String label) {
    }

    private static KeyLabel keyLabel(String dimension, SettleReconcileSupport.Metadata meta) {
        return switch (dimension) {
            case SettleOperatingConstants.DIM_CUSTOMER -> {
                String key = OaTexts.text(meta.customer());
                String label = firstNonEmpty(meta.customerShort(), meta.customerName(), key);
                yield new KeyLabel(key, label.isEmpty() ? SettleOperatingConstants.VERIFY_TEXT : label);
            }
            case SettleOperatingConstants.DIM_INDUSTRY -> {
                String key = OaTexts.text(meta.industry());
                yield new KeyLabel(key, key.isEmpty() ? SettleOperatingConstants.VERIFY_TEXT : key);
            }
            case SettleOperatingConstants.DIM_OWNER -> {
                String key = OaTexts.text(meta.owner());
                yield new KeyLabel(key, key.isEmpty() ? SettleOperatingConstants.VERIFY_TEXT : key);
            }
            default -> new KeyLabel(factKey(meta), firstNonEmpty(meta.projectName(), ""));
        };
    }

    private static String factKey(SettleReconcileSupport.Metadata meta) {
        return OaTexts.text(meta.customer());
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static final class DimGroup {
        private final String dimension;
        private final String key;
        private String label;
        private String projectName = "";
        private String customer = "";
        private String customerName = "";
        private String customerShort = "";
        private String industry = "";
        private String owner = "";
        private final Set<String> owners = new LinkedHashSet<>();
        private final Set<String> pendingVerify = new LinkedHashSet<>();
        private boolean snapshotSource;
        private boolean masterSource;
        private MetricsAcc metrics = new MetricsAcc();

        DimGroup(String dimension, String key, String label) {
            this.dimension = dimension;
            this.key = key;
            this.label = label;
        }

        void merge(SettleReconcileSupport.Metadata meta) {
            mergeVerify(meta);
            customer = first(customer, meta.customer());
            customerName = first(customerName, meta.customerName());
            customerShort = first(customerShort, meta.customerShort());
            industry = first(industry, meta.industry());
            owner = first(owner, meta.owner());
            if (meta.owners() != null) {
                owners.addAll(meta.owners());
            }
            refreshLabel();
        }

        private void mergeVerify(SettleReconcileSupport.Metadata meta) {
            if (meta.pendingVerify() != null) {
                pendingVerify.addAll(meta.pendingVerify());
            }
            if (SettleReconcileConstants.META_SNAPSHOT.equals(meta.metadataSource())) {
                snapshotSource = true;
            } else if (SettleReconcileConstants.META_MASTER.equals(meta.metadataSource())) {
                masterSource = true;
            }
        }

        private static String first(String current, String incoming) {
            return current.isEmpty() ? OaTexts.text(incoming) : current;
        }

        private void refreshLabel() {
            if (!SettleOperatingConstants.DIM_CUSTOMER.equals(dimension)) {
                if (label.isEmpty()) {
                    label = SettleOperatingConstants.VERIFY_TEXT;
                }
                return;
            }
            String candidate = firstNonEmpty(customerShort, customerName, customer);
            if (!candidate.isEmpty()) {
                label = candidate;
            } else if (label.isEmpty()) {
                label = SettleOperatingConstants.VERIFY_TEXT;
            }
        }

        GroupRow toRow() {
            String source = snapshotSource ? SettleReconcileConstants.META_SNAPSHOT
                    : masterSource ? SettleReconcileConstants.META_MASTER : "";
            List<String> ownersList = new ArrayList<>(owners);
            return new GroupRow(key, label.isEmpty() ? SettleOperatingConstants.VERIFY_TEXT : label,
                    customer, customerName, customerShort, industry, owner, ownersList,
                    new ArrayList<>(pendingVerify), !pendingVerify.isEmpty(), source, metrics.view());
        }
    }
}

package com.jc.oa.project.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.project.ProjectConstants;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.util.ArrayList;
import java.util.List;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapping.ProjectMapping;

/**
 * 三组多人 (0924-01 项目负责人 / 商务负责人 · 0925-01 第 2 条项目助理) 的落库计划 (V33 段①)。
 *
 * <p>口径与前端 src/data/projects.ts 的 nextNames + baseBody 逐字同型 (两处不许各说各话):</p>
 * <ul>
 * <li><b>数组键带了</b> → 以数组为准 (trim/去空/去重保序)，并把<b>首位回写单值</b>
 * {@code pm} / {@code biz_owner}。空数组就是「这次一位都不选」，真落空名单 ——
 * 名单是本域表单里的可编辑字段，维护抽屉每次都把当前名单整批发上来。</li>
 * <li><b>数组键没带</b> → 该组保持库里现值 (老读者/老报文只认单值，不该被顺手抹成空)。</li>
 * <li><b>只改单值的老调用方</b> ({@code pms} 缺、{@code pm} 带了且与库里现值不同) →
 * 塌缩为那一人，与前端 mock 轨同判 (「值没动就保持原多人名单，真改了才塌缩」)。</li>
 * <li>客户端发来的 {@code bizOwner} 一格<b>不参与</b>：兼容格恒由 {@code bizOwners[0]} 派生，
 * 否则数组与单值各说各话就是存出两套真相。</li>
 * </ul>
 *
 * <p>纯函数 (入参 = 请求 + 库里现值行)，不读 Spring 上下文、可脱离容器单测。
 * {@code current} 传 null = 新建路径，未带的组按「库里现值为空」处理。</p>
 */
public final class ProjectPersonnel {

    private ProjectPersonnel() {
    }

    /** 计划：四列的落库原文 (三列 JSONB 数组串 + 两格单值) */
    public record Plan(String pmsJson, String pm, String bizOwnersJson, String bizOwner, String assistantsJson) {
    }

    /** 算出本次要落的三组多人 */
    public static Plan plan(ProjectSaveRequest req, PrjProjectEntity current) {
        List<String> storedPms = current == null ? List.of() : ProjectMapping.nameList(current.getPms());
        List<String> storedBiz = current == null ? List.of() : ProjectMapping.nameList(current.getBizOwners());
        List<String> storedAssistants = current == null ? List.of() : ProjectMapping.nameList(current.getAssistants());
        String storedPm = current == null ? EMPTY : OaTexts.text(current.getPm());

        List<String> pms;
        boolean pmCollapsed = req.pms() == null && req.pm() != null
                && !ProjectMapping.trimToEmpty(req.pm()).equals(storedPm);
        if (req.pms() != null) {
            pms = ProjectMapping.normalizeExternal(req.pms());
        } else if (pmCollapsed) {
            pms = ProjectMapping.normalizeExternal(List.of(req.pm()));
        } else {
            pms = storedPms;
        }
        List<String> bizOwners = req.bizOwners() == null ? storedBiz : ProjectMapping.normalizeExternal(req.bizOwners());
        List<String> assistants = req.assistants() == null ? storedAssistants : ProjectMapping.normalizeExternal(req.assistants());

        // 单值兼容格只在「该组名单这次真的在写」时重派生：老行 (pms 空数组 + pm 拼接串) 被
        // 一次不动名单的编辑扫过时， firstName([]) 会把存量 pm 抹成空串 —— 那是数据丢失不是「不改」。
        boolean pmsWritten = req.pms() != null || pmCollapsed;
        String pm = pmsWritten ? ProjectMapping.firstName(pms) : storedPm;
        String storedBizOwner = current == null ? EMPTY : OaTexts.text(current.getBizOwner());
        String bizOwner = req.bizOwners() == null ? storedBizOwner : ProjectMapping.firstName(bizOwners);
        return new Plan(ProjectMapping.toJson(pms), pm, ProjectMapping.toJson(bizOwners),
                bizOwner, ProjectMapping.toJson(assistants));
    }

    /**
     * 三组名单的变更留痕 (前端 projectChanges 的 cmp 同口径：「项目负责人：A → B」，
     * 空名单出「—」)。一字未改的组不出一条 —— 假留痕会把「谁都没动过」写成「有人改过」。
     */
    public static List<String> changes(PrjProjectEntity before, Plan after) {
        List<String> out = new ArrayList<>();
        cmp(out, ProjectConstants.LABEL_PM, stored(before == null ? null : before.getPms(),
                before == null ? EMPTY : before.getPm()), ProjectMapping.nameList(after.pmsJson()));
        cmp(out, ProjectConstants.LABEL_BIZ, stored(before == null ? null : before.getBizOwners(),
                before == null ? EMPTY : before.getBizOwner()), ProjectMapping.nameList(after.bizOwnersJson()));
        cmp(out, ProjectConstants.LABEL_ASSISTANT, stored(before == null ? null : before.getAssistants(), EMPTY),
                ProjectMapping.nameList(after.assistantsJson()));
        return out;
    }

    /** 库里现值名单：数组列为空时回落单值兼容格 (0921 老行只有 pm 拼接串，读侧同前端 nameList 语义) */
    private static List<String> stored(String json, String single) {
        List<String> names = ProjectMapping.nameList(json);
        if (!names.isEmpty()) {
            return names;
        }
        // 老行 / 裸新建的 pm 列可以是 SQL NULL (V13 起就可空)，List.of(null) 会当场 NPE 回 500
        return ProjectMapping.normalizeExternal(List.of(ProjectMapping.trimToEmpty(single)));
    }

    private static void cmp(List<String> out, String label, List<String> from, List<String> to) {
        String before = ProjectMapping.namesText(from);
        String after = ProjectMapping.namesText(to);
        if (!before.equals(after)) {
            out.add(String.format(ProjectConstants.FMT_NAME_CHANGE, label, before, after));
        }
    }

    /**
     * 维护留痕 detail 拼装: 三组改动的逐组标签拼在计价段之前，分隔符「；」与前端
     * {@code projectChanges.join('；')} 同口径。名单一字未改时不出一条 (假留痕会把
     * 「谁都没动过」写成「有人改过」)，此时原样回计价段的兜底文案。
     */
    public static String mergeDetail(List<String> personnelChanges, String pricingDetail) {
        if (personnelChanges.isEmpty()) {
            return pricingDetail;
        }
        List<String> parts = new ArrayList<>(personnelChanges);
        parts.add(pricingDetail);
        return String.join(ProjectConstants.SEP_SEMI, parts);
    }

    /**
     * 【权限闸口】L6 的 mine 谓词载体：四组名一次给全 (pm ∪ pms ∪ members ∪ assistants)。
     * 读链 (BootstrapNarrower) 与写闸 (ScopeRules.touchable) 共用同一判据，加一组名两边都变。
     */
    public static ScopeRules.People scopeOf(PrjProjectEntity row) {
        return row == null ? new ScopeRules.People(null, null, null, null)
                : new ScopeRules.People(row.getPm(), row.getPms(), row.getMembers(), row.getAssistants());
    }

    /** ProjectTabScopeRules 判据载体: 含 pm/pms/bizOwner/bizOwners/members/assistants */
    public static com.jc.oa.common.permission.ProjectTabScopeRules.ProjectPeople tabPeopleOf(PrjProjectEntity row) {
        return row == null ? new com.jc.oa.common.permission.ProjectTabScopeRules.ProjectPeople(
                null, null, null, null, null, null)
                : new com.jc.oa.common.permission.ProjectTabScopeRules.ProjectPeople(
                        row.getPm(), row.getPms(), row.getBizOwner(), row.getBizOwners(),
                        row.getMembers(), row.getAssistants());
    }
}

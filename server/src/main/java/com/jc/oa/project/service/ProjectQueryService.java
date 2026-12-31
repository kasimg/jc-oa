package com.jc.oa.project.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectCustomerLockResult;
import com.jc.oa.project.dto.ProjectCustomerUnlinkResult;
import com.jc.oa.project.dto.ProjectDailyView;
import com.jc.oa.project.dto.ProjectPartyView;
import com.jc.oa.project.dto.ProjectPricingTreeView;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.DailyReportLogEntity;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.DailyReportLogMapper;
import com.jc.oa.project.mapper.DailyReportMapper;
import com.jc.oa.project.mapper.PrjChangeLogMapper;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import com.jc.oa.project.mapper.PrjCustomerStageMapper;
import com.jc.oa.project.mapper.PrjPersonnelRefMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapper.ProjectDeleteRefMapper;
import com.jc.oa.project.service.support.PricingComboSupport;
import com.jc.oa.common.base.MasterDeleteSupport;
import java.util.HashSet;
import java.util.Set;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapping.ProjectMapping;

/**
 * 项目读服务 (聚合行): rows/rowOf/rowOfCode 三读口一源; 计价段装配走
 * {@link ProjectPricingAssembler} (三层树 + legacy 投影), done 与日报解耦 (V297)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ProjectQueryService {

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjChangeLogMapper changeLogMapper;
    private final DailyReportMapper dailyMapper;
    private final DailyReportLogMapper dailyLogMapper;
    private final PrjCustomerRefMapper customerRefMapper;
    private final PrjPersonnelRefMapper personnelRefMapper;
    private final PrjCustomerStageMapper customerStageMapper;
    private final ProjectPricingAssembler pricingAssembler;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;
    private final ProjectDeleteRefMapper deleteRefMapper;
    private final ProjectCustomerLockQueryService customerLockQuery;
    private final ProjectCustomerUnlinkQueryService customerUnlinkQuery;

    public List<ProjectRowView> rows() {
        List<PrjProjectEntity> projects = projectMapper.selectList(Wrappers.<PrjProjectEntity>lambdaQuery()
                .orderByDesc(PrjProjectEntity::getCreatedAt).orderByDesc(PrjProjectEntity::getId));
        if (projects.isEmpty()) {
            return List.of();
        }
        Map<Long, String> nicks = nicknames();
        Map<Long, PrjCustomerRefMapper.CustomerNameRef> custs = customerNames();
        Map<Long, String> contactNames = ProjectContactAssembler.names(customerRefMapper.customerContacts());
        List<PrjPricingEntity> pricing = pricingMapper.selectList(
                Wrappers.<PrjPricingEntity>lambdaQuery().orderByAsc(PrjPricingEntity::getId));
        List<DailyReportEntity> daily = dailyMapper.selectList(Wrappers.<DailyReportEntity>lambdaQuery()
                .orderByDesc(DailyReportEntity::getReportDate).orderByDesc(DailyReportEntity::getId));
        Map<Long, List<PrjPricingEntity>> pricingByProject = groupPricing(pricing);
        Map<Long, List<DailyReportEntity>> dailyByProject = groupDaily(daily);
        Map<Long, String> stageNames = stageNames();
        Set<Long> pending = pendingProjectIds();
        List<Long> ids = projects.stream().map(PrjProjectEntity::getId).toList();
        RoleView role = roleViews.current();
        List<ProjectCustomerLockResult> locks = customerLockQuery.forProjects(ids, role);
        List<ProjectRowView> out = new ArrayList<>(projects.size());
        for (int i = 0; i < projects.size(); i++) {
            PrjProjectEntity p = projects.get(i);
            List<DailyReportEntity> projectDaily = dailyByProject.getOrDefault(p.getId(), List.of());
            List<PrjPricingEntity> projectPricing = pricingByProject.getOrDefault(p.getId(), List.of());
            out.add(assemble(p, projectPricing, projectDaily,
                    List.of(), List.of(), nicks, custs, contactNames, stageNames,
                    pending.contains(p.getId()), locks.get(i), ProjectCustomerUnlinkResult.none()));
        }
        return out;
    }

    private static Map<Long, List<PrjPricingEntity>> groupPricing(List<PrjPricingEntity> pricing) {
        Map<Long, List<PrjPricingEntity>> map = new LinkedHashMap<>();
        for (PrjPricingEntity row : pricing) {
            if (row.getProjectId() != null) {
                map.computeIfAbsent(row.getProjectId(), k -> new ArrayList<>()).add(row);
            }
        }
        return map;
    }

    private static Map<Long, List<DailyReportEntity>> groupDaily(List<DailyReportEntity> daily) {
        Map<Long, List<DailyReportEntity>> map = new LinkedHashMap<>();
        for (DailyReportEntity row : daily) {
            if (row.getProjectId() != null) {
                map.computeIfAbsent(row.getProjectId(), k -> new ArrayList<>()).add(row);
            }
        }
        return map;
    }

    public ProjectRowView rowOf(long id) {
        PrjProjectEntity p = ProjectErrorCode.NOT_FOUND.require(projectMapper.selectById(id));
        Map<Long, String> nicks = nicknames();
        Map<Long, PrjCustomerRefMapper.CustomerNameRef> custs = customerNames();
        Map<Long, String> contactNames = ProjectContactAssembler.names(customerRefMapper.customerContacts());
        List<PrjPricingEntity> pricing = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, id).orderByAsc(PrjPricingEntity::getId));
        List<DailyReportEntity> daily = dailyMapper.selectList(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, id)
                .orderByDesc(DailyReportEntity::getReportDate).orderByDesc(DailyReportEntity::getId));
        List<PrjChangeLogEntity> logs = changeLogMapper.selectList(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, id).orderByAsc(PrjChangeLogEntity::getId));
        List<DailyReportLogEntity> dailyLogs = daily.isEmpty() ? List.of()
                : dailyLogMapper.selectList(Wrappers.<DailyReportLogEntity>lambdaQuery()
                        .in(DailyReportLogEntity::getReportId, reportIds(daily))
                        .orderByAsc(DailyReportLogEntity::getId));
        boolean pending = deleteRefMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_PROJECT, String.valueOf(id)));
        RoleView role = roleViews.current();
        ProjectCustomerLockResult lock = customerLockQuery.forProject(id, role);
        ProjectCustomerUnlinkResult unlink = customerUnlinkQuery.unlinkHints(List.of(p), role)
                .getOrDefault(id, ProjectCustomerUnlinkResult.none());
        return assemble(p, pricing, daily, logs, dailyLogs, nicks, custs, contactNames, stageNames(),
                pending, lock, unlink);
    }

    public ProjectRowView rowOfCode(String code) {
        return rowOf(ProjectPricingSupport.require(projectMapper, code).getId());
    }

    /**
     * 项目页签行集 (GET /api/projectTabs?tab=): 值域闸 PRJ-0066 + 点闸 PRJ-0067 (服务内判点,
     * act:project.tab.<签>) + 按签裁行 (行 = ProjectRowView 同 /api/projects, 顺序同源)。
     */
    public List<ProjectRowView> tabRows(String tab) {
        String key = tabKey(tab);
        if (!pointGate.holds(String.format(ProjectConstants.FMT_TAB_POINT, key))) throw ProjectErrorCode.TAB_FORBIDDEN.of();
        List<ProjectRowView> all = rows();
        if (ProjectConstants.TAB_ALL.equals(key)) {
            return all;
        }
        String nick = roleViews.current().nickname();
        if (!OaTexts.hasText(nick)) {
            return List.of();
        }
        return all.stream().filter(r -> tabMatch(r, key, nick)).toList();
    }

    /** 单签行谓词: pm=负责人组(pm/pms) / biz=bizOwners/bizOwner / member=members / assistant=assistants */
    private static boolean tabMatch(ProjectRowView r, String tab, String nick) {
        return switch (tab) {
            case ProjectConstants.TAB_PM -> nick.equals(r.pm()) || r.pms().contains(nick);
            case ProjectConstants.TAB_BIZ -> r.bizOwners().contains(nick) || nick.equals(r.bizOwner());
            case ProjectConstants.TAB_MEMBER -> r.members().contains(nick);
            case ProjectConstants.TAB_ASSISTANT -> r.assistants().contains(nick);
            default -> false;
        };
    }

    /** tab 值域归一: 缺/空/词表外一律 PRJ-0066 (不回落其它签) */
    private static String tabKey(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null || !ProjectConstants.TABS.contains(value)) throw ProjectErrorCode.TAB_INVALID.of();
        return value;
    }

    private static List<Long> reportIds(List<DailyReportEntity> daily) {
        return daily.stream().map(DailyReportEntity::getId).toList();
    }

    private Map<Long, String> stageNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PrjCustomerStageEntity row : customerStageMapper.selectList(
                Wrappers.<PrjCustomerStageEntity>lambdaQuery())) {
            out.put(row.getId(), OaTexts.text(row.getName()));
        }
        return out;
    }

    private Map<Long, String> nicknames() {
        Map<Long, String> nicks = new LinkedHashMap<>();
        for (PrjPersonnelRefMapper.NickRef row : personnelRefMapper.nicknames()) {
            if (row.uid() != null && row.nick() != null) {
                nicks.put(row.uid(), row.nick());
            }
        }
        return nicks;
    }

    private Map<Long, PrjCustomerRefMapper.CustomerNameRef> customerNames() {
        Map<Long, PrjCustomerRefMapper.CustomerNameRef> out = new LinkedHashMap<>();
        for (PrjCustomerRefMapper.CustomerNameRef row : customerRefMapper.customerNames()) {
            if (row.id() != null) {
                out.put(row.id(), row);
            }
        }
        return out;
    }

    private ProjectRowView assemble(PrjProjectEntity p, List<PrjPricingEntity> pricing,
            List<DailyReportEntity> daily, List<PrjChangeLogEntity> logs,
            List<DailyReportLogEntity> dailyLogs, Map<Long, String> nicks,
            Map<Long, PrjCustomerRefMapper.CustomerNameRef> custs, Map<Long, String> contactNames,
            Map<Long, String> stageNames, boolean deletePending, ProjectCustomerLockResult lock,
            ProjectCustomerUnlinkResult unlink) {
        ProjectPricingTreeView tree = pricingAssembler.assemble(p.getId(), p, pricing);
        List<String> csIds = ProjectPricingSupport.customerStageIds(p.getCustomerStageIds(),
                p.getCustomerStageId());
        List<String> csNames = new ArrayList<>();
        for (String csId : csIds) {
            csNames.add(stageNames.getOrDefault(PricingComboSupport.parseId(csId), EMPTY));
        }
        Object projectAr = tree.pricingRows().isEmpty() ? ProjectMapping.outPrice(p.getArPrice())
                : tree.pricingRows().get(0).ar();
        ProjectRowView row = new ProjectRowView(p.getCode(), OaTexts.text(p.getName()),
                OaTexts.text(p.getPm()), ProjectMapping.stateText(p.getStatus()),
                ProjectMapping.customerCell(p), ProjectMapping.customerName(p, custs),
                ProjectMapping.customerShort(p, custs),
                ProjectContactAssembler.rows(p.getCustomerContacts(), contactNames),
                ProjectMapping.date(p.getStartOn()), ProjectMapping.date(p.getEndOn()),
                ProjectMapping.accuracyCell(p), ProjectMapping.dateTime(p.getCreatedAt()),
                ProjectMapping.parseList(p.getAcceptanceStages()),
                ProjectMapping.parseList(p.getTags()), ProjectMapping.parseList(p.getMembers()),
                ProjectMapping.insiders(p), tree.parties(), tree.pricing(), tree.lines(),
                projectAr,
                csIds.isEmpty() ? EMPTY : csIds.get(0),
                csNames.isEmpty() ? EMPTY : csNames.get(0),
                ProjectLogAssembler.logs(logs, nicks), ProjectLogAssembler.pricingLogs(logs, nicks),
                dailyRows(daily), ProjectLogAssembler.dailyLogs(dailyLogs),
                ProjectLogAssembler.urges(logs),
                ProjectMapping.nameList(p.getPms()), ProjectMapping.nameList(p.getBizOwners()),
                OaTexts.text(p.getBizOwner()), ProjectMapping.nameList(p.getAssistants()),
                ProjectMapping.createdByCell(p, nicks), csIds, csNames, tree.pricingRows(), deletePending,
                lock.locked(), lock.reasons(), lock.guide(), unlink.hasLinks(), unlink.docs());
        RoleView role = roleViews.current();
        return role.supplierSession() ? supplierRow(row, role.sid()) : row;
    }

    /** 供应商会话行投影 (计划档 §3.3 J1/J2): 只留公开标量与本家 parties/daily, 其余置空/空数组/0 */
    private static ProjectRowView supplierRow(ProjectRowView r, String own) {
        List<ProjectPartyView> parties = r.parties().stream().filter(p -> p.sup().equals(own)).toList();
        List<ProjectDailyView> daily = r.daily().stream().filter(d -> d.sup().equals(own)).toList();
        return new ProjectRowView(r.id(), r.name(), r.pm(), r.state(), EMPTY, EMPTY, EMPTY, List.of(),
                r.started(), r.deadline(), EMPTY, EMPTY, List.of(), List.of(), List.of(), 0,
                parties, List.of(), List.of(), EMPTY, EMPTY, EMPTY,
                List.of(), List.of(), daily, List.of(), List.of(), List.of(), List.of(),
                EMPTY, List.of(), EMPTY, List.of(), List.of(), List.of(), r.deletePending(),
                false, List.of(), EMPTY, false, List.of());
    }

    /** 审批在途删除的项目 id 集 (form_type=2130 status=1 且目标类型=project) */
    private Set<Long> pendingProjectIds() {
        Set<Long> ids = new HashSet<>();
        for (String ext : deleteRefMapper.pendingExts(MasterDeleteSupport.FORM_TYPE)) {
            if (MasterDeleteSupport.TARGET_PROJECT.equals(MasterDeleteSupport.targetTypeOf(ext))) {
                Long id = OaTexts.longOr(MasterDeleteSupport.targetIdOf(ext), null);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private List<ProjectDailyView> dailyRows(List<DailyReportEntity> daily) {
        List<ProjectDailyView> out = new ArrayList<>();
        for (DailyReportEntity d : daily) {
            Map<String, Object> qty = ProjectMapping.parseMap(d.getQty());
            out.add(new ProjectDailyView(ProjectMapping.date(d.getReportDate()),
                    d.getSupplierId() == null ? ProjectConstants.DAILY_ALL : ProjectMapping.supNo(d.getSupplierId()),
                    OaTexts.text(d.getByName()),
                    qty.containsKey(ProjectConstants.QUALITY) ? qty.get(ProjectConstants.QUALITY) : EMPTY,
                    qty.get(ProjectConstants.REMARK) instanceof String remark ? remark : EMPTY,
                    qty.get(ProjectConstants.ITEMS) instanceof List<?> items ? List.copyOf(items) : List.of(),
                    ProjectMapping.parseMap(d.getPeople())));
        }
        return out;
    }
}

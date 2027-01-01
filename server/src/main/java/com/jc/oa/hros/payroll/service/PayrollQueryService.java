package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupOfEmployeeView;
import com.jc.oa.hros.payroll.dto.PayrollGroupOptionView;
import com.jc.oa.hros.payroll.dto.PayrollGroupView;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollMemberView;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMapper;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 薪酬读服务: 项目/模板/薪资配置详情含成员/按员工反查配置; V291 起组名启用位成员走考勤只读投影。 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollQueryService {

    private final PayrollItemMapper itemMapper;
    private final PayrollTemplateMapper templateMapper;
    private final PayrollGroupMapper groupMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final OrgDataScopeService dataScope;
    private final PayrollZoneService zoneService;
    private final PayrollZoneValidator zoneValidator;

    /** 项目全量列表 (非分页, 下拉口径; sort_order 升序、id 升序; 停用行携带回显) */
    public List<PayrollItemView> itemList() {
        return itemMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollItemEntity>lambdaQuery()
                .orderByAsc(PayrollItemEntity::getSortOrder).orderByAsc(PayrollItemEntity::getId), PayrollItemEntity::getZone))
                .stream().map(PayrollMapping::itemView).toList();
    }

    /** 模板分页: keyword 模糊模板名; id 倒序 */
    public PageView<PayrollTemplateView> templatePage(String keyword, long page, long size) {
        String like = OaTexts.text(OaTexts.trim(keyword));
        Page<PayrollTemplateEntity> result = templateMapper.selectPage(
                PageSupport.of(page, size),
                PayrollZoneSqlSupport.query(Wrappers.<PayrollTemplateEntity>lambdaQuery()
                        .like(OaTexts.hasText(like), PayrollTemplateEntity::getName, like)
                        .orderByDesc(PayrollTemplateEntity::getId), PayrollTemplateEntity::getZone));
        List<PayrollTemplateView> rows = result.getRecords().stream()
                .map(PayrollMapping::templateView).toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /**
     * 模板候选 (2026-11-07 数据源单源刀): 全量未删模板 (薪资组「适用模板」唯一数据源),
     * id 升序稳定; 无分页 (演示量级, 前端过滤) —— 禁再借 /payroll/templates 分页读口拉候选。
     */
    public List<PayrollTemplateView> templateOptions() {
        return templateMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollTemplateEntity>lambdaQuery()
                .orderByAsc(PayrollTemplateEntity::getId), PayrollTemplateEntity::getZone)).stream().map(PayrollMapping::templateView).toList();
    }

    /** 薪资配置候选 (V291 合组刀): 绑定考勤组未删的配置窄投影 (含停用考勤组, enabled 前端自裁), id 升序; 无分页。
     *  孤儿配置行 (考勤组已删) 不进候选, 由投影单查直接排除。 */
    public List<PayrollGroupOptionView> groupOptions() {
        Map<Long, PayrollZoneService.GroupZoneInfo> zones = zoneService.allGroupZones().stream()
                .collect(Collectors.toMap(PayrollZoneService.GroupZoneRow::groupId,
                        PayrollZoneService.GroupZoneRow::toInfo, (a, b) -> a));
        return attendanceRefMapper.attGroupOptions(
                        PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId()).stream()
                .filter(row -> zoneService.groupMatchesCurrentZone(zones.getOrDefault(row.attGroupId(),
                        PayrollZoneService.GroupZoneInfo.NORMAL_INFO)))
                // 排班制考勤组仅不在管理区候选 (SAL-1145 同口径): 保密区/基地薪酬可配置, 管理区隐藏
                .filter(row -> !Integer.valueOf(2).equals(row.attendanceType())
                        || PayrollZoneHolder.confidential() || PayrollZoneHolder.isBase())
                .map(row -> new PayrollGroupOptionView(row.salGroupId(), OaTexts.text(row.name()),
                        row.enabled())).toList();
    }

    /** 组模板启用项目 (列序=item_ids 序, 停用不展开; 宽松版不套生成侧闸, 重算/补建用) */
    public List<PayrollItemEntity> templateEnabledItems(PayrollGroupEntity group) {
        PayrollTemplateEntity template = PayrollErrorCode.GROUP_TEMPLATE_UNAVAILABLE.require(findTemplateOrNull(group.getTemplateId()));
        Map<Long, PayrollItemEntity> byId = allItems().stream().collect(Collectors.toMap(PayrollItemEntity::getId, i -> i, (a, b) -> a));
        return OaJsonb.readStrList(template.getItemIds()).stream()
                .map(rawId -> byId.get(Long.parseLong(rawId)))
                .filter(item -> item != null && Boolean.TRUE.equals(item.getEnabled()))
                .toList();
    }

    /** 模板详情 (查无/非数字 SAL-1011) */
    public PayrollTemplateView templateDetail(Long id) {
        return PayrollMapping.templateView(PayrollErrorCode.TEMPLATE_NOT_FOUND.require(findTemplateOrNull(id)));
    }

    /** 配置详情 = 配置行 + 绑定考勤组成员; 双读键入口 (配置行 id 或考勤组 id; 无配置 = 查无 SAL-1020) */
    public PayrollGroupDetailView groupDetail(Long id, Long attendanceGroupId) {
        PayrollGroupEntity group = attendanceGroupId != null
                ? PayrollErrorCode.GROUP_NOT_FOUND.require(findGroupByAttendanceGroupId(attendanceGroupId))
                : PayrollErrorCode.GROUP_NOT_FOUND.require(findGroupOrNull(id));
        zoneValidator.requireGroupVisibleInCurrentZone(group, OaTexts.text(id == null ? attendanceGroupId : id));
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new PayrollGroupDetailView(groupView(group, 0), List.of());
        }
        List<Long> members = memberIdsOfAttGroup(group.getAttGroupId()).stream()
                .filter(memberId -> visible == null || visible.contains(memberId))
                .toList();
        Map<Long, String> names = employeeNames();
        List<PayrollMemberView> rows = members.stream()
                .map(memberId -> PayrollMapping.member(memberId, names.get(memberId)))
                .toList();
        return new PayrollGroupDetailView(groupView(group, members.size()), rows);
    }

    /** 单组组员列表 (细粒度读面; 配置查无 SAL-1020 —— 与「配置不存在则无成员」显式区分) */
    public List<PayrollMemberView> membersOf(Long groupId) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(findGroupOrNull(groupId));
        zoneValidator.requireGroupVisibleInCurrentZone(group, OaTexts.text(groupId));
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = employeeNames();
        return memberIdsOfAttGroup(group.getAttGroupId()).stream()
                .filter(memberId -> visible == null || visible.contains(memberId))
                .map(memberId -> PayrollMapping.member(memberId, names.get(memberId)))
                .toList();
    }

    /** 按员工反查所属薪资配置 (员工无考勤组/无配置 = found false; 非法/不可见同折, 读侧「未筛选」口径) */
    public PayrollGroupOfEmployeeView groupOfEmployee(String rawEmployeeId) {
        Long employeeId = OrgIdUtils.parseOrNull(rawEmployeeId);
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (employeeId == null || (visible != null && !visible.contains(employeeId))) {
            return new PayrollGroupOfEmployeeView(employeeId, false, null);
        }
        Long attGroupId = attGroupOfEmployee(employeeId);
        PayrollGroupEntity group = attGroupId == null ? null : findGroupByAttendanceGroupId(attGroupId);
        if (group == null) {
            return new PayrollGroupOfEmployeeView(employeeId, false, null);
        }
        if (!zoneService.groupMatchesCurrentZone(zoneService.zoneInfoOfGroup(group.getAttGroupId()))) {
            return new PayrollGroupOfEmployeeView(employeeId, false, null);
        }
        return new PayrollGroupOfEmployeeView(employeeId, true,
                groupView(group, memberIdsOfAttGroup(attGroupId).size()));
    }

    /** 绑定考勤组的未删成员 id (挂组行 id 升序 = 挂组时序; 未挂/考勤组已删 = 空集) */
    public List<Long> memberIdsOfAttGroup(Long attGroupId) {
        return attGroupId == null ? List.of() : attendanceRefMapper.membersOfAttGroup(attGroupId);
    }

    /** 员工当前所属考勤组 id (查无 = null) */
    public Long attGroupOfEmployee(Long employeeId) {
        return employeeId == null ? null : attendanceRefMapper.attGroupOfEmployee(employeeId);
    }

    /** 配置行 id → 绑定考勤组名 (缺失/已删 = null, 调用方折空串) */
    public String attGroupNameOf(Long salGroupId) { return salGroupId == null ? null : attGroupNamesById().get(salGroupId); }

    /** 绑定考勤组启用位 (配置未绑/考勤组已删/停用 = false) */
    public boolean attGroupEnabledOf(PayrollGroupEntity group) {
        return group.getAttGroupId() != null && Boolean.TRUE.equals(attendanceRefMapper.attGroupEnabled(group.getAttGroupId()));
    }

    private Map<Long, String> attGroupNamesById() {
        return attendanceRefMapper.attGroupNames(
                        PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId()).stream()
                .collect(Collectors.toMap(
                        PayrollAttendanceRefMapper.SalGroupAttNameRow::salGroupId,
                        row -> OaTexts.text(row.name()), (a, b) -> a));
    }

    /** 配置行视图装配 (组名/启用位取绑定考勤组) */
    private PayrollGroupView groupView(PayrollGroupEntity group, long memberCount) {
        String attName = attGroupNameOf(group.getId());
        return PayrollMapping.groupView(group, attName, attGroupEnabledOf(group),
                templateName(group.getTemplateId()), memberCount);
    }

    /** 按绑定考勤组反查配置行 (未绑/查无 = null; 未删行内 unique 兜底至多一行) */
    public PayrollGroupEntity findGroupByAttendanceGroupId(Long attendanceGroupId) {
        if (attendanceGroupId == null) { return null; }
        return groupMapper.selectOne(PayrollZoneSqlSupport.query(Wrappers.<PayrollGroupEntity>lambdaQuery()
                .eq(PayrollGroupEntity::getAttGroupId, attendanceGroupId)
                .last(OaConstants.SQL_LIMIT_ONE), PayrollGroupEntity::getZone));
    }

    // ==== 实体门面 (写侧守卫与回显共用; 可空语义方法族 null = 不存在/已删, 红线 10) ====

    public PayrollItemEntity findItemOrNull(Long id) {
        return PayrollZoneSqlSupport.selectById(itemMapper, PayrollItemEntity::getId, PayrollItemEntity::getZone, id);
    }

    public PayrollTemplateEntity findTemplateOrNull(Long id) {
        return PayrollZoneSqlSupport.selectById(templateMapper, PayrollTemplateEntity::getId, PayrollTemplateEntity::getZone, id);
    }

    public PayrollGroupEntity findGroupOrNull(Long id) {
        return PayrollZoneSqlSupport.selectById(groupMapper, PayrollGroupEntity::getId, PayrollGroupEntity::getZone, id);
    }

    /** 引用该项目的未删模板数 (删项目守卫 SAL-1004; JSONB 包含 apply 参数化, 照招聘 tags 口径) */
    public long templatesReferencingItem(Long itemId) {
        return templateMapper.selectCount(PayrollZoneSqlSupport.query(Wrappers.<PayrollTemplateEntity>lambdaQuery()
                .apply(PayrollConstants.ITEM_IDS_CONTAINS_SQL,
                        OaJsonb.write(List.of(String.valueOf(itemId)))), PayrollTemplateEntity::getZone));
    }

    /** 挂载该模板的未删组数 (删模板守卫 SAL-1014) */
    public long groupsUsingTemplate(Long templateId) {
        return groupMapper.selectCount(PayrollZoneSqlSupport.query(Wrappers.<PayrollGroupEntity>lambdaQuery()
                .eq(PayrollGroupEntity::getTemplateId, templateId), PayrollGroupEntity::getZone));
    }

    /** 未删员工投影全量行 (红线 D19b 维表反查单源: 对外只出 List<record>, 拼 Map 留在本类私有)。 */
    public List<PayrollEmployeeRefMapper.EmployeeRow> allEmployeeRows() {
        return employeeRefMapper.activeEmployees();
    }

    /** 门户自助身份员工 id (V121 工资条只看刀身份闸单源): sys_user id -> hros_employee.sys_user_id; 未绑定即 SAL-1052。 */
    public Long selfEmployeeId() {
        Long me = ActorUtils.idOrNull();
        Long employeeId = me == null ? null : employeeRefMapper.findEmployeeIdBySysUserId(me);
        return PayrollErrorCode.SELF_NOT_BOUND.require(employeeId);
    }

    /** 单行模板名 (组行拼列; 模板已删折空串由 Mapping 兜) */
    private String templateName(Long templateId) {
        PayrollTemplateEntity template = findTemplateOrNull(templateId);
        return template == null ? null : template.getName();
    }

    /** 组名行 (拼列批查投影; 具名 record 防 Map 出参, 红线①) */
    public record GroupNameRow(long groupId, String name) {}

    /** 全部配置的绑定考勤组名行 (V291 合组刀; 月表/报表拼列批查, 缺失不入结果由调用方折占位) */
    public List<GroupNameRow> allGroupNameRows() {
        return attendanceRefMapper.attGroupNames(
                        PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId()).stream()
                .map(row -> new GroupNameRow(row.salGroupId(), OaTexts.text(row.name()))).toList();
    }

    /** 全部工资项目实体 (规则拼列批查; 含停用 —— 拼列展示口径) */
    public List<PayrollItemEntity> allItems() {
        return itemMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollItemEntity>lambdaQuery()
                .orderByAsc(PayrollItemEntity::getSortOrder).orderByAsc(PayrollItemEntity::getId), PayrollItemEntity::getZone));
    }

    /** 单员工投影行 (档案/结算写闸消费; 查无 = null) */
    public PayrollEmployeeRefMapper.EmployeeRow employeeRowOf(Long employeeId) {
        return employeeId == null ? null
                : allEmployeeRows().stream().filter(e -> e.employeeId() == employeeId).findFirst().orElse(null);
    }

    /** 单项目名快照 (档案明细拼列消费; 查无 = null 由调用方折「已删除项目」占位) */
    public String itemNameOrNull(Long itemId) {
        PayrollItemEntity item = itemId == null ? null : findItemOrNull(itemId);
        return item == null ? null : item.getName();
    }

    /** 单员工名快照 (操作记录 detail 消费; 查无折空串由调用方 OaTexts 兜) */
    public String employeeNameOf(Long employeeId) {
        return employeeId == null ? null : employeeNames().get(employeeId);
    }

    private Map<Long, String> employeeNames() {
        return allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                PayrollEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }
}

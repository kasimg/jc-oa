package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.ClosedDepartmentsReadResult;
import com.jc.oa.hros.org.dto.DepartmentHistoryReadResult;
import com.jc.oa.hros.org.dto.DepartmentEmployeesReadResult;
import com.jc.oa.hros.org.dto.DepartmentSelectReadResult;
import com.jc.oa.hros.org.dto.DepartmentsReadResult;
import com.jc.oa.hros.org.dto.EmployeeLabelEmployeesReadResult;
import com.jc.oa.hros.org.dto.EmployeeLabelsReadResult;
import com.jc.oa.hros.org.dto.JobCategoriesReadResult;
import com.jc.oa.hros.org.dto.JobChannelsReadResult;
import com.jc.oa.hros.org.dto.JobGradeStatusReadResult;
import com.jc.oa.hros.org.dto.JobGradeUsedReadResult;
import com.jc.oa.hros.org.dto.JobGradesReadResult;
import com.jc.oa.hros.org.dto.JobGroupsReadResult;
import com.jc.oa.hros.org.dto.JobLevelTreeReadResult;
import com.jc.oa.hros.org.dto.JobLevelsReadResult;
import com.jc.oa.hros.org.dto.JobPositionsReadResult;
import com.jc.oa.hros.org.dto.OrgPositionOptionsReadResult;
import com.jc.oa.hros.org.dto.OrgTypesReadResult;
import com.jc.oa.hros.org.dto.PositionHistoryReadResult;
import com.jc.oa.hros.org.dto.PositionsReadResult;
import com.jc.oa.hros.org.dto.WorkAreaHistoryReadResult;
import com.jc.oa.hros.org.dto.WorkAreasReadResult;
import com.jc.oa.hros.org.dto.WorkCityListReadResult;
import com.jc.oa.hros.org.dto.WorkDistrictsReadResult;
import com.jc.oa.hros.org.dto.WorkPlacesReadResult;
import com.jc.oa.hros.org.service.OrgDepartmentEmployeeQueryService;
import com.jc.oa.hros.org.service.OrgDepartmentQueryService;
import com.jc.oa.hros.org.service.OrgChangeHistoryQueryService;
import com.jc.oa.hros.org.service.OrgEmployeeLabelQueryService;
import com.jc.oa.hros.org.service.OrgJobCategoryQueryService;
import com.jc.oa.hros.org.service.OrgJobChannelQueryService;
import com.jc.oa.hros.org.service.OrgJobLevelQueryService;
import com.jc.oa.hros.org.service.OrgJobPositionQueryService;
import com.jc.oa.hros.org.service.OrgPositionHistoryQueryService;
import com.jc.oa.hros.org.service.OrgPositionQueryService;
import com.jc.oa.hros.org.service.OrgTypeQueryService;
import com.jc.oa.hros.org.service.OrgWorkAreaQueryService;
import com.jc.oa.hros.org.service.OrgWorkPlaceQueryService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 组织架构域读端点 (B9b 唯一读轨): GET /api/org/* 经 {@link ReadGate} 过闸出壳
 * {rows, hiddenColumns}; 一期读键全部 readAcl=["*"] (登录即可读, 不新建权限点体系),
 * 行裁 scope=all —— 复刻一期无员工数据, 组织树/岗位无行级可见性差异。
 */
@Tag(name = "组织架构", description = "部门树/岗位类别树/岗位分页/职级 (读)")
@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgDepartmentEmployeeQueryService departmentEmployeeQueryService;
    private final OrgChangeHistoryQueryService changeHistoryQueryService;
    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgPositionQueryService positionQueryService;
    private final OrgPositionHistoryQueryService positionHistoryQueryService;
    private final OrgJobLevelQueryService jobLevelQueryService;
    private final OrgJobChannelQueryService jobChannelQueryService;
    private final OrgJobPositionQueryService jobPositionQueryService;
    private final OrgTypeQueryService typeQueryService;
    private final OrgEmployeeLabelQueryService employeeLabelQueryService;
    private final OrgWorkAreaQueryService workAreaQueryService;
    private final OrgWorkPlaceQueryService workPlaceQueryService;

    @GetMapping("/org-types")
    @Operation(summary = "组织类型字典", description = "13 预置类只读字典 (翻案依据 org.md §7.2: 原站租户侧启停写口不可观测)")
    public ApiResult<OrgTypesReadResult> orgTypes() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_ORG_TYPES,
                typeQueryService.list(), roles.current(), OrgTypesReadResult::new));
    }

    @GetMapping("/departments")
    @Operation(summary = "部门树", description = "全量未删部门组树, sort 升序; 节点带直属子部门数")
    public ApiResult<DepartmentsReadResult> departments() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_DEPARTMENTS,
                departmentQueryService.tree(), roles.current(), DepartmentsReadResult::new));
    }

    @GetMapping("/department/closed")
    @Operation(summary = "部门回收站", description = "已停用部门按停用日期倒序; 附操作人与父链文本")
    public ApiResult<ClosedDepartmentsReadResult> closedDepartments() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_DEPARTMENTS,
                changeHistoryQueryService.closedList(), roles.current(), ClosedDepartmentsReadResult::new));
    }

    @GetMapping("/department/history")
    @Operation(summary = "部门变更记录", description = "按部门 id 出留痕, 时间倒序; content 为中文一句 + addDt 毫秒")
    public ApiResult<DepartmentHistoryReadResult> departmentHistory(
            @RequestParam(required = false) String departmentId) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_DEPARTMENTS,
                changeHistoryQueryService.history(departmentId), roles.current(),
                DepartmentHistoryReadResult::new));
    }

    @GetMapping("/department/employees")
    @Operation(summary = "部门直属员工", description = "在职 (试用/正式/待离职) 员工行; 只出身份/岗位/状态, "
            + "敏感列不收; departmentId 查无折 ORG-1001")
    public ApiResult<DepartmentEmployeesReadResult> departmentEmployees(
            @RequestParam(required = false) String departmentId) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_DEPARTMENTS,
                departmentEmployeeQueryService.list(departmentId), roles.current(),
                DepartmentEmployeesReadResult::new));
    }

    @GetMapping("/department/select-search")
    @Operation(summary = "部门平铺搜索", description = "仅启用部门; name 模糊可空; 每行带 fullName 全路径")
    public ApiResult<DepartmentSelectReadResult> departmentSelectSearch(
            @RequestParam(required = false) String name) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_DEPARTMENTS,
                departmentQueryService.selectSearch(name), roles.current(), DepartmentSelectReadResult::new));
    }

    @GetMapping("/job-categories")
    @Operation(summary = "岗位类别树", description = "全量未删类别组树; 节点带直属岗位数")
    public ApiResult<JobCategoriesReadResult> jobCategories() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_CATEGORIES,
                categoryQueryService.tree(), roles.current(), JobCategoriesReadResult::new));
    }

    @GetMapping("/job-positions")
    @Operation(summary = "职务字典", description = "原站 job_position/simple_list; 扁平行集按 sort 升序, 附 sortText")
    public ApiResult<JobPositionsReadResult> jobPositions() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_POSITIONS,
                jobPositionQueryService.list(), roles.current(), JobPositionsReadResult::new));
    }

    @GetMapping("/positions")
    @Operation(summary = "岗位分页列表", description = "keyword 模糊名称/编码; categoryId/departmentId 精确; "
            + "支持 colFilters/sortKey/sortDir; 筛选值非法 (非数字) 同「未筛选」不报错")
    public ApiResult<PositionsReadResult> positions(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_POSITIONS,
                positionQueryService.page(keyword, OrgIdUtils.parseOrNull(categoryId),
                        OrgIdUtils.parseOrNull(departmentId), colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), PositionsReadResult::new));
    }

    @GetMapping("/positions/options")
    @Operation(summary = "岗位候选 (数据源单源刀)", description = "全量未删岗位窄投影 (含停用, 回显与"
            + "合并目标都要选得到), id 升序; 无分页 (演示量级, 前端过滤) —— 全站岗位下拉唯一数据源, "
            + "禁再借 /org/positions 分页读口拉候选")
    public ApiResult<OrgPositionOptionsReadResult> positionOptions() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_POSITION_OPTIONS,
                positionQueryService.options(), roles.current(), OrgPositionOptionsReadResult::new));
    }

    @GetMapping("/position/history")
    @Operation(summary = "岗位变更记录", description = "原站 job_title/history/list?id=; "
            + "创建/改名/停用/启用中文一句留痕, 时间倒序")
    public ApiResult<PositionHistoryReadResult> positionHistory(
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_POSITIONS,
                positionHistoryQueryService.history(id), roles.current(),
                PositionHistoryReadResult::new));
    }

    @GetMapping("/job-levels")
    @Operation(summary = "职级列表", description = "通道 + 职等升序; 旧序列字段照实回显 (兼容镜像)")
    public ApiResult<JobLevelsReadResult> jobLevels() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_LEVELS,
                jobLevelQueryService.list(), roles.current(), JobLevelsReadResult::new));
    }

    @GetMapping("/job-channels")
    @Operation(summary = "职级通道列表", description = "原站 job_level/channel/list; 行带 currentLevelCount 现数")
    public ApiResult<JobChannelsReadResult> jobChannels() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_CHANNELS,
                jobChannelQueryService.channelList(), roles.current(), JobChannelsReadResult::new));
    }

    @GetMapping("/job-groups")
    @Operation(summary = "职级分组列表", description = "原站 job_level/group/list; 行带所属通道名")
    public ApiResult<JobGroupsReadResult> jobGroups() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_CHANNELS,
                jobChannelQueryService.groupList(), roles.current(), JobGroupsReadResult::new));
    }

    @GetMapping("/job-levels/tree")
    @Operation(summary = "职级树", description = "按通道分组的一层树 (原站 tree 为带通道字段的平铺行, "
            + "沙箱分组属结构裁量); channelId/groupId 可空过滤")
    public ApiResult<JobLevelTreeReadResult> jobLevelTree(
            @RequestParam(required = false) String channelId,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_LEVELS,
                jobLevelQueryService.tree(channelId, groupId), roles.current(),
                JobLevelTreeReadResult::new));
    }

    @GetMapping("/job-levels/grades")
    @Operation(summary = "职等候选", description = "原站 grade/list; 恒回 1..100")
    public ApiResult<JobGradesReadResult> jobGrades() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_LEVELS,
                jobLevelQueryService.gradeList(), roles.current(), JobGradesReadResult::new));
    }

    @GetMapping("/job-levels/grade-status")
    @Operation(summary = "职等开关观测", description = "原站 grade/status GET 只读; 租户开关写口不可观测, 不做启停")
    public ApiResult<JobGradeStatusReadResult> jobGradeStatus() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_LEVELS,
                jobLevelQueryService.gradeStatus(), roles.current(), JobGradeStatusReadResult::new));
    }

    @GetMapping("/job-levels/grade-used-list")
    @Operation(summary = "职等占用分布", description = "原站 grade/used_list; channelId 必填, groupId 可空")
    public ApiResult<JobGradeUsedReadResult> jobGradeUsedList(
            @RequestParam(required = false) String channelId,
            @RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_JOB_LEVELS,
                jobLevelQueryService.gradeUsed(channelId, groupId), roles.current(),
                JobGradeUsedReadResult::new));
    }

    @GetMapping("/employee-labels")
    @Operation(summary = "员工标签列表", description = "原站 employee_label_list; 扁平单层, "
            + "员工数取统计列 (bind 写链回写, V158)")
    public ApiResult<EmployeeLabelsReadResult> employeeLabels() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_EMPLOYEE_LABELS,
                employeeLabelQueryService.list(), roles.current(), EmployeeLabelsReadResult::new));
    }

    @GetMapping("/employee-labels/{id}/employees")
    @Operation(summary = "某标签已挂员工", description = "挂人抽屉打开预勾选; 查无/非数字 id 回空集")
    public ApiResult<EmployeeLabelEmployeesReadResult> employeeLabelEmployees(
            @PathVariable String id) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_EMPLOYEE_LABELS,
                employeeLabelQueryService.employeeIdsOf(OrgIdUtils.parseOrNull(id)),
                roles.current(), EmployeeLabelEmployeesReadResult::new));
    }

    @GetMapping("/work-areas")
    @Operation(summary = "工作区域树", description = "原站 work_area/tree; 空数据回单个 unknown_group "
            + "虚拟根 (不入库), 有数据按 parent_id 组树, 层级上限 3")
    public ApiResult<WorkAreasReadResult> workAreas() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_WORK_AREAS,
                workAreaQueryService.tree(), roles.current(), WorkAreasReadResult::new));
    }

    @GetMapping("/work-area/history")
    @Operation(summary = "工作区域变更记录", description = "原站 work_area/history?areaId=; "
            + "新建/改名中文一句留痕, 时间倒序; 非数字/虚拟根回空集")
    public ApiResult<WorkAreaHistoryReadResult> workAreaHistory(
            @RequestParam(required = false) String areaId) {
        return ApiResult.ok(gate.page(OrgConstants.KEY_WORK_AREAS,
                workAreaQueryService.history(areaId), roles.current(),
                WorkAreaHistoryReadResult::new));
    }

    @GetMapping("/work-places")
    @Operation(summary = "工作地点列表", description = "原站 work_place/list; 全量行集按 sort/id 升序, "
            + "省市名由沙箱区划字典现拼")
    public ApiResult<WorkPlacesReadResult> workPlaces() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_WORK_PLACES,
                workPlaceQueryService.list(), roles.current(), WorkPlacesReadResult::new));
    }

    @GetMapping("/work-places/work-city-list")
    @Operation(summary = "已用城市聚合", description = "原站 work_city_list: 按工作地点实际使用城市聚合 "
            + "(非区划字典全量), 附地点数")
    public ApiResult<WorkCityListReadResult> workCityList() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_WORK_PLACES,
                workPlaceQueryService.workCityList(), roles.current(),
                WorkCityListReadResult::new));
    }

    @GetMapping("/work-districts")
    @Operation(summary = "区划下拉字典", description = "沙箱常量字典 (GB/T 2260 码); 原站区划 id 不可观测, "
            + "见 OrgWorkDistrictConstants 偏离注释")
    public ApiResult<WorkDistrictsReadResult> workDistricts() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_WORK_PLACES,
                workPlaceQueryService.districtOptions(), roles.current(),
                WorkDistrictsReadResult::new));
    }
}

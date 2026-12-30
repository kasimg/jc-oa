package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.PersonnelFieldsEditReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelFieldsInfoReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFacetsReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelRosterQueryParams;
import com.jc.oa.hros.personnel.dto.PersonnelRosterReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelRosterSearchRequest;
import com.jc.oa.hros.personnel.dto.PersonnelRosterStatsReadResult;
import com.jc.oa.hros.personnel.service.PersonnelFieldQueryService;
import com.jc.oa.hros.personnel.service.PersonnelRosterQueryService;
import com.jc.oa.hros.personnel.service.PersonnelRosterSearchService;
import com.jc.oa.hros.personnel.util.PersonnelFilterUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人事字段层读端点: 花名册 (27 键行)、员工统计卡、高级搜索、字段字典 info/edit、列头。
 * 全部经 {@link ReadGate} 出壳; 读键复用 personnelEmployees/personnelEmployee (一期 readAcl 全放行)。
 */
@Tag(name = "人事-花名册与字段", description = "花名册/员工统计卡/字段字典/列头 (读)")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelFieldReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelRosterQueryService rosterQueryService;
    private final PersonnelRosterSearchService rosterSearchService;
    private final PersonnelFieldQueryService fieldQueryService;

    @GetMapping("/roster")
    @Operation(summary = "花名册分页", description = "type tab 码: -1待入职/1试用/2在职/3待离职/4已离职/7正式/"
            + "10即将转正/19异常/20全职; 缺省 = 在册 (1/2/3); keyword 模糊姓名/工号/手机; "
            + "workStatus 逗号多值; hireDate/contract 区间为闭区间 (yyyy-MM-dd)")
    public ApiResult<PersonnelRosterReadResult> roster(
            PersonnelRosterQueryParams query,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                rosterQueryService.page(PersonnelFilterUtils.toFilter(query), page, size),
                roles.current(), PersonnelRosterReadResult::new));
    }

    @GetMapping("/roster/facets")
    @Operation(summary = "花名册列交叉分面", description = "跳过 facetCol 自身条件计算联动候选项与命中数, "
            + "共享主列表筛选与组织数据范围, limit 默认并封顶 200")
    public ApiResult<PersonnelRosterFacetsReadResult> rosterFacets(
            PersonnelRosterQueryParams query,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                rosterQueryService.facets(PersonnelFilterUtils.toFilter(query), facetCol, facetKw, limit),
                roles.current(), PersonnelRosterFacetsReadResult::new));
    }

    @GetMapping("/roster/stats")
    @Operation(summary = "员工统计卡", description = "在册 (试用/正式/待离职) 总数与用工性质/在职状态切片")
    public ApiResult<PersonnelRosterStatsReadResult> rosterStats() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE_STATS,
                rosterQueryService.stats(), roles.current(), PersonnelRosterStatsReadResult::new));
    }

    @GetMapping("/roster/search")
    @Operation(summary = "花名册高级搜索", description = "沙箱自定义契约 (原站 query_format 恒 500): "
            + "field/op/value 三个重复查询参数按下标配对, 条件之间 AND; op 仅 contains/eq/gte/lte; "
            + "系统字段 18 个键 (文本/数值/日期三档) + field_ 自定义字段 (仅 contains/eq); 响应形状同 /roster")
    public ApiResult<PersonnelRosterReadResult> rosterSearch(
            @RequestParam(required = false) Integer type,
            @RequestParam(required = false) List<String> field,
            @RequestParam(required = false) List<String> op,
            @RequestParam(required = false) List<String> value,
            @RequestParam(required = false) Long page,
            @RequestParam(required = false) Long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                rosterSearchService.search(searchRequest(type, field, op, value, page, size)),
                roles.current(), PersonnelRosterReadResult::new));
    }

    /** 三列重复参数按下标配对 (最短列截断; 任一列为空 = 无搜索条件) */
    private static PersonnelRosterSearchRequest searchRequest(Integer type, List<String> field,
            List<String> op, List<String> value, Long page, Long size) {
        List<PersonnelRosterSearchRequest.Condition> conditions = new ArrayList<>();
        if (field != null && op != null && value != null) {
            int count = Math.min(field.size(), Math.min(op.size(), value.size()));
            for (int i = 0; i < count; i++) {
                conditions.add(new PersonnelRosterSearchRequest.Condition(
                        field.get(i), op.get(i), value.get(i)));
            }
        }
        return new PersonnelRosterSearchRequest(type, conditions, page, size);
    }

    @GetMapping("/fields/info")
    @Operation(summary = "员工字段字典", description = "5 section / 22 组 / 178 系统字段 + 自定义字段")
    public ApiResult<PersonnelFieldsInfoReadResult> fieldsInfo() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE,
                fieldQueryService.info(), roles.current(), PersonnelFieldsInfoReadResult::new));
    }

    @GetMapping("/fields/edit")
    @Operation(summary = "员工编辑表单字段", description = "在职/基本/联系三组 (62 系统键 + 自定义) "
            + "+ 已关闭的「与本公司员工关系」组")
    public ApiResult<PersonnelFieldsEditReadResult> fieldsEdit() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE,
                fieldQueryService.edit(), roles.current(), PersonnelFieldsEditReadResult::new));
    }

    @GetMapping("/list-header")
    @Operation(summary = "花名册列头", description = "action 缺省 employee; 返回 62 系统字段 + 自定义字段 + "
            + "选中列完整对象数组 (固定 6 列恒在最前)")
    public ApiResult<PersonnelListHeaderReadResult> listHeader(
            @RequestParam(required = false, defaultValue = "employee") String action) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEES,
                fieldQueryService.header(action), roles.current(), PersonnelListHeaderReadResult::new));
    }
}

package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelEntrySignTexts;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.EntryLinkView;
import com.jc.oa.hros.personnel.dto.EntrySignFieldsReadResult;
import com.jc.oa.hros.personnel.dto.EntrySubmissionReadResult;
import com.jc.oa.hros.personnel.dto.EntrySubmissionView;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.IntentRowView;
import com.jc.oa.hros.personnel.dto.IntentSaveRequest;
import com.jc.oa.hros.personnel.dto.IntentsReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.service.PersonnelEntryLinkWriteService;
import com.jc.oa.hros.personnel.service.PersonnelIntentQueryService;
import com.jc.oa.hros.personnel.service.PersonnelIntentWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 入职入口层端点: 待入职池 (列表/分面/建档/放弃/删除)、批量确认入职、入职登记表字段配置。
 */
@Tag(name = "人事-入职", description = "待入职池与批量确认入职")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelIntentController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelIntentQueryService queryService;
    private final PersonnelIntentWriteService writeService;
    private final PersonnelEntryLinkWriteService entryLinkService;

    @GetMapping("/intent/list")
    @Operation(summary = "待入职列表")
    public ApiResult<IntentsReadResult> list(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_INTENTS,
                queryService.page(WorkStatusEnum.NOT_FILLED.code(), keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), IntentsReadResult::new));
    }

    @GetMapping("/intent/list/facets")
    @Operation(summary = "待入职列表列交叉分面")
    public ApiResult<IntentsReadResult> listFacets(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_INTENTS,
                queryService.facets(WorkStatusEnum.NOT_FILLED.code(), keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), IntentsReadResult::new));
    }

    @GetMapping("/intent/give-up-list")
    @Operation(summary = "放弃入职列表")
    public ApiResult<IntentsReadResult> giveUpList(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_INTENTS,
                queryService.page(WorkStatusEnum.GIVE_UP.code(), keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), IntentsReadResult::new));
    }

    @GetMapping("/intent/give-up-list/facets")
    @Operation(summary = "放弃入职列表列交叉分面")
    public ApiResult<IntentsReadResult> giveUpListFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_INTENTS,
                queryService.facets(WorkStatusEnum.GIVE_UP.code(), keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), IntentsReadResult::new));
    }

    @GetMapping("/entry-sign/fields")
    @Operation(summary = "入职登记表字段配置")
    public ApiResult<EntrySignFieldsReadResult> entrySignFields() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_ENTRY_SIGN_FIELDS,
                PersonnelEntrySignTexts.blocks(), roles.current(), EntrySignFieldsReadResult::new));
    }

    @GetMapping("/intent/entry-submission")
    @Operation(summary = "登记表提交结果")
    public ApiResult<EntrySubmissionReadResult> entrySubmission(@RequestParam String id) {
        EntrySubmissionView submission = entryLinkService.submission(id);
        List<EntrySubmissionView> rows = submission.submittedAt() == null
                ? List.of() : List.of(submission);
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_ENTRY_SUBMISSION, rows,
                roles.current(), EntrySubmissionReadResult::new));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/intent/entry-link")
    @Operation(summary = "生成入职登记链接")
    public ApiResult<EntryLinkView> entryLink(@Valid @RequestBody PersonnelIdRequest req) {
        return ApiResult.ok(entryLinkService.createOrReuse(req.id()));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/intent/save")
    @Operation(summary = "建档/编辑待入职")
    public ApiResult<IntentRowView> save(@Valid @RequestBody IntentSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/intent/give-up")
    @Operation(summary = "放弃入职")
    public ApiResult<FlowBatchResultView> giveUp(@Valid @RequestBody BatchIdsRequest req) {
        return ApiResult.ok(writeService.giveUp(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/intent/delete")
    @Operation(summary = "删除待入职记录")
    public ApiResult<FlowBatchResultView> delete(@Valid @RequestBody BatchIdsRequest req) {
        return ApiResult.ok(writeService.delete(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/employee/bulk-confirm-entry")
    @Operation(summary = "批量确认入职")
    public ApiResult<FlowBatchResultView> bulkConfirmEntry(
            @Valid @RequestBody BatchIdsRequest req) {
        return ApiResult.ok(writeService.bulkConfirm(req));
    }
}

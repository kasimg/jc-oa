package com.jc.oa.asset.controller;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.dto.AssetImportPreviewView;
import com.jc.oa.asset.dto.AssetImportRequest;
import com.jc.oa.asset.dto.AssetRemoveRequest;
import com.jc.oa.asset.dto.AssetIssueRequest;
import com.jc.oa.asset.dto.AssetRepairCloseRequest;
import com.jc.oa.asset.dto.AssetSaveRequest;
import com.jc.oa.asset.dto.AssetImportView;
import com.jc.oa.asset.dto.AssetWarnSaveRequest;
import com.jc.oa.asset.dto.AssetWarnSaveView;
import com.jc.oa.asset.dto.AssetWholeView;
import com.jc.oa.asset.service.AssetFlowWriteService;
import com.jc.oa.asset.service.AssetLedgerExportService;
import com.jc.oa.asset.service.AssetWriteService;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.jc.oa.common.file.DownloadSupport;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 固定资产写端点 —— /assets 页写链, 动作名取自本仓
 * 前端 {@code src/data/assets.ts} 的写函数 (createAsset/updateAsset 双态合一 = save /
 * removeAsset = remove / applyImport 落库 = import / saveAssetWarn = warn;
 * AS5 入库审核 audit 已下线)。**手工登记流转 (原 addFlow = flow) 已随 2026-10-20 收口退役** ——
 * 流转登记一律走申请单五单 (V52 四单 + V70 归还单) 钩子落账; 受限手工直写两动作 =
 * 登记修复 repairClose (独立点, 授权先只 admin) + 手动分配 issue (V80, 手工流转「分配」方向复活)。
 *
 * <p>HTTP 恒 200, 业务失败走 envelope code (AST-0001~0012, 拦截句与前端护栏逐字同源)。
 * 返回体一律「写后整键」{assetItems, assetLogs} (先例), import 在其上加
 * {created, updated, skipped, issues} 计数。DTO 不挂 Bean Validation —— 必填与值域一律在
 * service 判 (CoAcct 先例, 两轨同一句人话)。</p>
 *
 * <p>闸口: save/remove/import/warn 四动作同吃两点任一命中 {@code asset.edit}
 * (树点 act:asset.edit, admin/gm/hr 持有) ∪ {@code finance:assetEdit} (若依 sys_menu 281,
 * admin/finance 经 sys_role_menu 持有) —— V23 建表时就预留的页面功能点, 零新增点; 员工只有
 * 280 页面点 (finance:asset) 无编辑点, 写请求 403 (V23 划界: 员工自助看名下随 t2.11,
 * 本期只读)。repairClose 独挂 {@code asset.repairClose} (V71 树点, 现仅 admin)。</p>
 */
@Tag(name = "固定资产", description = "一物一码台账 + 流转记录现算持有人/状态 (AS2 折旧计提已下线)")
@RestController
@RequestMapping("/api/asset")
@RequiredArgsConstructor
public class AssetWriteController {

    private final AssetWriteService writeService;
    private final AssetFlowWriteService flowWriteService;
    private final AssetLedgerExportService ledgerExportService;

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping("/save")
    @Operation(summary = "新增/编辑资产", description = "id 空 = 新增 (服务端发号, 一物一码建档后不可改); 返回写后整键")
    public ApiResult<AssetWholeView> save(@RequestBody AssetSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping("/remove")
    @Operation(summary = "删除资产", description = "有流转拦截 (报废/丢失请登记流转); 软删")
    public ApiResult<AssetWholeView> remove(@RequestBody AssetRemoveRequest req) {
        return ApiResult.ok(writeService.remove(req));
    }

    @RequiresPoint(AssetConstants.REPAIR_CLOSE_POINT)
    @PostMapping("/repairClose")
    @Operation(summary = "登记修复", description = "受限维修闭环入口 (asset.repairClose 闸, 授权先只 admin): 「维修中」才可登记 (AST-0026), 同事务落修复流转 + 维修记录置已完成; 流转登记走申请单, 手工流转端点已退役")
    public ApiResult<AssetWholeView> repairClose(@RequestBody AssetRepairCloseRequest req) {
        return ApiResult.ok(flowWriteService.repairClose(req));
    }

    @RequiresPoint(AssetConstants.ISSUE_POINT)
    @PostMapping("/issue")
    @Operation(summary = "手动分配资产",
            description = "受限直写入口 (asset.issue 闸, 授权先只 admin): 「闲置」且不在借才可分配 (AST-0031/0032),"
                    + " 同事务落领用流转 (who=手填使用人, dueOn 恒空=长期配发); 常规领用走申请单钩子")
    public ApiResult<AssetWholeView> issue(@RequestBody AssetIssueRequest req) {
        return ApiResult.ok(flowWriteService.issue(req));
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping("/import")
    @Operation(summary = "CSV 批量导入", description = "AS6 只建不覆盖: 编号人工化必读必判重 / 判重 SN 优先跳行 / 坏行整行不导; 状态列忽略, 持有人+起提日期可导 (填持有人必一起填日期, 落库同事务补记领用)")
    public ApiResult<AssetImportView> importCsv(@RequestBody AssetImportRequest req) {
        return ApiResult.ok(writeService.importCsv(req));
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "文件导入预览 (xlsx/xls/csv)", description = "只解析不落库: sheet 名含「资产/台账」认主表否则第一张; xlsx 前端读不了, 预览必须后端算; 确认后同文件走 /import/file")
    public ApiResult<AssetImportPreviewView> importPreview(@RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        return ApiResult.ok(writeService.previewFile(file));
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping(value = "/import/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "文件批量导入 (xlsx/xls/csv)", description = "与 CSV 轨同一解析器同一落库段: 编号必读必判重 / SN 判重优先跳行 / 坏行整行不导; 持有人+起提日期可导 (补记领用); 上限沿用全站 multipart 30MB")
    public ApiResult<AssetImportView> importFile(@RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        return ApiResult.ok(writeService.importFile(file));
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping("/ledger-export")
    @Operation(summary = "台账/模板 xlsx 生成", description = "二进制直出 (不走 envelope): template=false 出 18 列在册台账, true 只出表头=下载模板; 公司/类别/租赁/易耗品四列带下拉; 前端 fetch+blob 落盘")
    public ResponseEntity<Resource> ledgerExport(@RequestParam(name = AssetConstants.PARAM_TEMPLATE,
            defaultValue = AssetConstants.TEMPLATE_DEFAULT) boolean template) {
        byte[] bytes = ledgerExportService.exportXlsx(template);
        String fileName = template ? AssetConstants.FILE_NAME_TEMPLATE : AssetConstants.FILE_NAME_XLSX;
        return DownloadSupport.attachment(bytes, fileName, MediaType.APPLICATION_OCTET_STREAM);
    }

    @RequiresPoint({AssetConstants.EDIT_POINT, AssetConstants.FINANCE_EDIT_POINT})
    @PostMapping("/warn")
    @Operation(summary = "库存预警配置保存", description = "AS6: 前端按字典现渲染后整组提交, 服务端按提交集同步 (提交集外删行, minQty null=不预警); 读写复用 asset.edit")
    public ApiResult<AssetWarnSaveView> warn(@RequestBody AssetWarnSaveRequest req) {
        return ApiResult.ok(writeService.saveWarn(req));
    }
}

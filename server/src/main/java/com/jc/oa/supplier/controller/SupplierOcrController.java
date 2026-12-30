package com.jc.oa.supplier.controller;

import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.ocr.dto.OcrExtractRequest;
import com.jc.oa.ocr.dto.OcrExtractView;
import com.jc.oa.ocr.service.OcrExtractService;
import com.jc.oa.supplier.SupplierConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商材料图片识别提取 (唯一写端点): 前端传「单据类型 + 已上传附件路径」, 回「字段键 → 建议值 + 缺口」。
 * 识别结果只预填表单, 落库走各域既有写链 (人工确认后才保存)。
 * 权限 = 供应商档案编辑 ∪ 供应商自助编辑 **任一** (FileController /upload 同款静态任一闸:
 * 商务直改与供应商门户首填/变更两形态都要能用); 关联域按本端点权限点钉 supplier 传给
 * {@link OcrExtractService}, 编排再精判 path 必须 supplier 域图片, 防持点账号跨域白嫖识别。
 * 2026-11-07 域边界从严刀期3包H 自 ocr 迁入 (认供应商权限点即归 supplier): URL / 权限点 / 出入参 / 错误码逐字不变;
 * 识别基建 (GLM 通道 / 解析框架 / 编排) 留 ocr, 经门面 {@link OcrExtractService} 消费。
 */
@Tag(name = "图片识别提取", description = "单据类型注册制 (每种单据一个 *Parser 类), 识别只出建议值")
@RestController
@RequestMapping("/api/ocr")
@RequiredArgsConstructor
public class SupplierOcrController {

    private final OcrExtractService service;

    @Operation(summary = "识别提取 (type + 已传附件 path)")
    @RequiresPoint({SupplierConstants.EDIT_POINT, SupplierConstants.SELF_EDIT_POINT})
    @PostMapping("/extract")
    public ApiResult<OcrExtractView> extract(@Valid @RequestBody OcrExtractRequest req) {
        return ApiResult.ok(service.extract(req, FileConstants.BIZ_SUPPLIER));
    }
}

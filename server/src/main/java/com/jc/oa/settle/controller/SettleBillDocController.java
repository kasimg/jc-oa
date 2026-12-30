package com.jc.oa.settle.controller;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillExportRequest;
import com.jc.oa.settle.service.SettleBillDocService;
import com.jc.oa.settle.service.SettleBillExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 结算单下载件 (二进制直出, 非行集读键): GET /api/settle/bill-doc?id=SB-… → .docx;
 * POST /api/settle/bill-export → 两 sheet xlsx (明细+汇总, 按筛选跨页全量)。
 * Word 主站与门户共用 (D1 盖章件单源); 权限/范围闸在 service ({@link SettleBillDocService#render}:
 * 供应商只能取自己的单, 内部须持结算读点且非全量范围限可见项目关联单, 已退回禁下), 内部角色与结算单读端点同面。
 * 读端点豁免有据: 返回二进制流不吃 ReadGate 行裁/fieldAcl (同 FileController 附件流先例);
 * 导出为 POST 写闸 (bill.note 点复用, finance/admin/两总监), 金额键 settleBills 本属 moneyExempt 全员明文。
 */
@Tag(name = "结算单下载件", description = "结算单 Word 模板下载 + 两 sheet Excel 导出 (二进制)")
@RestController
@RequestMapping("/api/settle")
@RequiredArgsConstructor
public class SettleBillDocController {

    private final SettleBillDocService docService;
    private final SettleBillExportService exportService;

    @GetMapping("/bill-doc")
    @Operation(summary = "下载结算单 Word",
            description = "服务端按模板现填 .docx (甲方原文固定, 乙方/协议号/签署日期取供应商档案当前值); "
                    + "供应商会话只能取自己的单 (越权 AUTH-403), 单不存在 STL-0001")
    public ResponseEntity<Resource> billDoc(@RequestParam(name = SettleConstants.ID) String id) {
        SettleBillDocService.Doc doc = docService.render(id);
        return DownloadSupport.attachment(doc.bytes(), doc.fileName(),
                MediaType.parseMediaType(SettleConstants.DOC_MIME));
    }

    @RequiresPoint(SettleConstants.BILL_NOTE_POINT)
    @PostMapping("/bill-export")
    @Operation(summary = "导出结算单三 sheet xlsx",
            description = "按页面筛选四条件 (kw/state/month/payer) 跨页全量: 明细一申请一行 "
                    + "(同单多申请多行单信息重复) + 汇总供应商×付款月含合计行 + 付款历史一笔登记一行; "
                    + "二进制直出不走 envelope, 前端 fetch+blob 落盘")
    public ResponseEntity<Resource> billExport(@RequestBody SettleBillExportRequest req) {
        SettleBillExportService.ExportFile file = exportService.export(req);
        return DownloadSupport.attachment(file.bytes(), file.fileName(), MediaType.APPLICATION_OCTET_STREAM);
    }
}
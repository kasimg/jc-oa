package com.jc.oa.customer.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.dto.ContractView;
import com.jc.oa.customer.dto.ContractSaveRequest;
import com.jc.oa.customer.service.ContractWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户合同写端点 (E3, 契约 customer.md §5-B) —— 动作式 POST /api/contracts/&lt;action&gt;,
 * 动作名 = 本仓前端 src/data/contracts.ts 的 saveContract。
 *
 * <p>抓包零写样本, 本类形状属本仓自定义; HTTP 恒 200, 业务失败走 envelope code。
 * 契约 §5-B 当年预留的三个动作名里只落 {@code save} 一个: 本仓合同页的写入口只有那张
 * 新增/编辑大表单 (收款节点与附件是表单内的数组行, 终止日无输入项 —— 状态由日期算、不给手改),
 * 故 endContract / addContractTerm 没有调用点, 不凭空造端点。</p>
 *
 * <p>返回行 ApiResult&lt;ContractView&gt; 直返, 脱敏走新链 (PR4 补刀): ContractView 挂 @JsonFilter+
 * @PolicyKey("contracts"), 顶层 amount 与 terms[].amount 挂 @Masked(HIDE), 脱敏角色
 * (money=false) 回读的行两处 amount 已删, 不因写一次而白捡 —— 逐字节由 golden-face1 存真钉
 * (RowEchoMasker/narrowKey 两条老链均已退役, FA2 末刀)。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 写端点 controller 形状照此 —— {@code @RequiresPoint} +
 * {@code @Valid @RequestBody} 请求 record + 一行委托 service; 业务判断一律不进 controller。</p>
 */
@Tag(name = "客户合同", description = "合同主档与收款节点 (状态由日期推算)")
@RestController
@RequestMapping("/api/contracts")
@RequiredArgsConstructor
public class ContractController {

    private final ContractWriteService writeService;

    @RequiresPoint(CustomerConstants.CONTRACT_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑合同",
            description = "id 缺省即新增; 16 列整单覆盖, terms/files/projectIds JSONB 原文直透; 返回行同 bootstrap 形状")
    public ApiResult<ContractView> save(@Valid @RequestBody ContractSaveRequest req) {
        // 脱敏收窄由 ContractView 的 @JsonFilter 序列化期按 fieldAcl[contracts] 判定 (平价 MaskParityTest)
        return ApiResult.ok(writeService.save(req));
    }
}

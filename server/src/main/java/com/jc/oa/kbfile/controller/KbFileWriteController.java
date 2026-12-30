package com.jc.oa.kbfile.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.dto.KbFileAssignBatchRequest;
import com.jc.oa.kbfile.dto.KbFileAssignBatchView;
import com.jc.oa.kbfile.dto.KbFileAssignRequest;
import com.jc.oa.kbfile.dto.KbFileDeleteView;
import com.jc.oa.kbfile.dto.KbFileSaveRequest;
import com.jc.oa.kbfile.dto.KbFileSaveView;
import com.jc.oa.kbfile.service.KbFileWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公司资料写端点 (KB4, 任务计划 2026-10-19 刀④) —— /api/kbfile 两动作:
 * save (新增/编辑合一, {@code act:kbfile.upload} 一把锁) 与
 * delete (双语义物理删: 删自己的无需点 / 持 {@code act:kbfile.deleteAny} 删任意人)。
 *
 * <p>delete 不挂 @RequiresPoint —— 注解是静态闸, WriteGateInterceptor 按 URI 查
 * writeAcl 会把「删自己传的」先拦死 (双语义走不到方法内动态判); 照 MsgController#read
 * 「只动自己的行, 个人自助动作无闸口」先例走 NO_GATE_PATHS (生成器) +
 * WRITE_ENDPOINT_ALLOWLIST (ArchUnit) 双登记, 权限判定在
 * {@link KbFileWriteService#remove} 方法内动态判 (PointGate.holds, 照
 * FileController.download / NextCodeService 先例), 双语义都不满足 → AUTH-403。</p>
 *
 * <p>HTTP 恒 200, 业务失败走 envelope code (KBF-0001~0004); 删除越权例外走
 * AUTH-403 信封 (与写闸同形)。上传本体 (multipart 落盘) 归 FileController (KB5),
 * 本端点只收落盘后的附件元数据数组。</p>
 */
@Tag(name = "规章制度", description = "公司级文件资料 (写)")
@RestController
@RequestMapping("/api/kbfile")
@RequiredArgsConstructor
public class KbFileWriteController {

    private final KbFileWriteService writeService;

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑规章制度",
            description = "id 空 = 新增, 非空 = 编辑 (created_by/created_at 不改); "
                    + "title 必填 ≤200 / cat 必填 (存字典名称) / note 选填 / "
                    + "files 附件元数据全量新数组 (可后补); 返回写后整行")
    public ApiResult<KbFileSaveView> save(@RequestBody KbFileSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/assign")
    @Operation(summary = "规章制度下载分配 (行级)",
            description = "复用 kbfile.upload 一把锁; deptIds(含子树)/roleIds/userIds 已配置维度 AND, "
                    + "三维全空 = 仅上传人/admin 可见; 返回写后整行")
    public ApiResult<KbFileSaveView> assign(@RequestBody KbFileAssignRequest req) {
        return ApiResult.ok(writeService.assign(req));
    }

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/assign/batch")
    @Operation(summary = "规章制度下载分配 (批量覆盖)",
            description = "复用 kbfile.upload 一把锁; 所选 ids 统一覆盖为同一份分配 (单事务, 任一行查无整批回滚); "
                    + "返回写后整批行")
    public ApiResult<KbFileAssignBatchView> assignBatch(@RequestBody KbFileAssignBatchRequest req) {
        return ApiResult.ok(writeService.assignBatch(req));
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除规章制度 (双语义物理删)",
            description = "删自己的 (created_by = 当前用户) 无需权限点; "
                    + "删别人的要求 kbfile.deleteAny; 双语义都不满足 → AUTH-403。"
                    + "物理删行 + 逐附件删落盘文件 (盘失败 log 不阻断)")
    public ApiResult<KbFileDeleteView> delete(@RequestParam(KbFileConstants.PARAM_ID) long id) {
        return ApiResult.ok(writeService.remove(id));
    }
}

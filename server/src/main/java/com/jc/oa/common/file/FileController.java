package com.jc.oa.common.file;

import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.common.web.CommonErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 附件上传/下载/预览 (E5) — 全站唯一文件通道, 各业务域写端点仍收 JSON, 只在附件项里多带 path。
 *
 * <p>鉴权按本仓既定语义 {@code anyRequest.authenticated} 走会话, 不需 SecurityConfig 额外放行:
 * 下载/预览是浏览器直接导航的 GET, Cookie Session 天然带上; 门户与主站同主体 (LoginPrincipal)。</p>
 *
 * <p>上传侧的写闸 (KB5 分闸): 静态闸 {@code @RequiresPoint} 挂八点任一 (七域业务点 + kbfile.upload,
 * 集合 = {@link FileConstants#BIZ_POINTS} 七点 ∪ kbfile 点), 生成器导出 policy 单格; 方法内按
 * biz 精判 —— biz=kbfile 要 {@link FileConstants#KBFILE_UPLOAD_POINT}, 其余值仍判上传点集任一
 * (kbfile 点不串业务域, 业务点也不串 kbfile)。两道闸分工: 静态闸拦「一个业务点都没有」的账号
 * (HTTP 403 拦在方法外), 方法内拦「持 A 域点往 B 域传」; KB5 前无分闸是因为无第二域,
 * 挂点集与消费域同点即天然等价。审批域 (2026-10-29) 不走本口: 指派即授权, 传件走
 * {@code /upload-approval} 登录口 (静态点闸拦「无任何业务点的普通员工」会误伤审批发起人)。</p>
 *
 * <p>下载/预览侧归属闸 (FX6): StoredFile 没有独立归属表, 唯一关联域 = 路径首段 (store 唯一生成
 * 形状保证)。kbfile 域文件 = 下载分配闸 (任务计划 2026-12-15: SPI {@link FileBizReadGate} 委托
 * kbfile 域 KbFileAssignGate —— 未分配全员可读, 已分配 = 名单 ∪ 上传人 ∪ admin, 孤儿 path
 * 维持登录即可读旧语义; 菜单/读键两道外闸已挡 supplier 门户侧),
 * approval 域文件 = 登录即可读 (指派即授权: 申请人/审批人/抄送人都开得了; 附件 path 不带单据
 * 关联, 相关性闸在审批详情 APR-1060), report 域同款 (V203 全员填报), 其余域按该域写点
 * ({@link FileConstants#BIZ_POINTS}), 首段不在名单 (缺关联, 外来/历史文件) 退回「任一上传点」
 * 兜底 —— 判据走 {@link PointGate}, 无点折 AUTH-403。</p>
 */
@Tag(name = "文件存储")
@RestController
@RequestMapping("/api/file")
@RequiredArgsConstructor
public class FileController {

    private final FileStore store;
    private final FilePreviewService previewService;
    private final PointGate gate;
    private final List<FileBizReadGate> bizReadGates;
    private final List<FileBizZipSource> bizZipSources;

    /** /upload: multipart 落盘, 返 {name,size(字节),type,path} 供前端塞进各域附件项。
     *  静态闸八点任一 (七域业务点 + kbfile.upload); biz=approval 不收 —— 走 /upload-approval */
    @Operation(summary = "上传附件 (multipart)")
    @RequiresPoint({FileConstants.SETTLE_BILL_UPLOAD_POINT, FileConstants.REIM_APPLY_POINT,
            FileConstants.AR_ENTRY_POINT, FileConstants.CONTRACT_EDIT_POINT,
            FileConstants.SUPPLIER_SELF_EDIT_POINT, FileConstants.KBFILE_UPLOAD_POINT,
            FileConstants.PERSONNEL_EMPLOYEE_EDIT_POINT, FileConstants.DEMAND_UPLOAD_POINT,
            FileConstants.INQUIRY_UPLOAD_POINT})
    @PostMapping("/upload")
    public ApiResult<FileUploadView> upload(@RequestParam(FileConstants.PARAM_BIZ) String biz,
            @RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        // V173: 打卡照片只在 POST /api/checkin/punch 内部落盘 (照片必须与打卡信号成对留证), 通用口不接本域
        if (FileConstants.BIZ_CHECKIN.equals(biz)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        // 2026-10-29 审批域指派即授权: 传件走 /upload-approval 登录口, 本口不接 (防持别域点串域传审批件)
        if (FileConstants.BIZ_APPROVAL.equals(biz)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        if (!gate.holds(uploadPoints(biz))) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        FileStore.Stored stored = store.store(biz, file);
        return ApiResult.ok(new FileUploadView(stored.name(), stored.size(), stored.type(), stored.path()));
    }

    /** /upload-approval (2026-10-29): 审批域附件专用上传口 —— 指派即授权, 登录即可传;
     *  biz 服务端固定 approval 不收参 (无串域面), 大小/类型校验与落盘同 {@link FileStore}。
     *  写闸豁免见 ArchitectureTest WRITE_ENDPOINT_ALLOWLIST + GenPermissionPolicy NO_GATE 登记 */
    @Operation(summary = "上传审批附件 (multipart, 登录即可)")
    @PostMapping("/upload-approval")
    public ApiResult<FileUploadView> uploadApproval(
            @RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        if (gate.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        FileStore.Stored stored = store.store(FileConstants.BIZ_APPROVAL, file);
        return ApiResult.ok(new FileUploadView(stored.name(), stored.size(), stored.type(), stored.path()));
    }

    /** /upload-report (V203): 工作汇报附件专用上传口 —— 全员填报登录即可传, biz 服务端固定
     *  report 不收参 (无串域面); 照 approval 专口先例 (普通员工无业务点, 通用口会误伤填报人)。
     *  写闸豁免见 ArchitectureTest WRITE_ENDPOINT_ALLOWLIST + GenPermissionPolicy NO_GATE 登记 */
    @Operation(summary = "上传工作汇报附件 (multipart, 登录即可)")
    @PostMapping("/upload-report")
    public ApiResult<FileUploadView> uploadReport(
            @RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        if (gate.supplierSession()) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        FileStore.Stored stored = store.store(FileConstants.BIZ_REPORT, file);
        return ApiResult.ok(new FileUploadView(stored.name(), stored.size(), stored.type(), stored.path()));
    }

    /** /download: 附件下载 (二进制, 不走 ApiResult envelope); 归属闸无点折 200 + AUTH-403 信封,
     * 路径非法或文件缺失仍回 200 + FILE-0001 */
    @Operation(summary = "下载附件")
    @GetMapping("/download")
    public ResponseEntity<Resource> download(@RequestParam(FileConstants.PARAM_PATH) String path) {
        if (!readAllowed(path)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return store.download(path);
    }

    /** /preview: 同 download 的归属闸/REL_PATH 校验全套; 响应分流在 {@link FilePreviewService} ——
     *  原生 pdf/图片 inline 原字节; Office 懒转 PDF 缓存 (失败/超时/缺 soffice 回退 attachment);
     *  不支持格式 attachment 原字节 */
    @Operation(summary = "预览附件 (原生 inline / Office 转 PDF / 回退下载)")
    @GetMapping("/preview")
    public ResponseEntity<Resource> preview(@RequestParam(FileConstants.PARAM_PATH) String path) {
        if (!readAllowed(path)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return previewService.preview(path);
    }

    /** /zip (2026-12-16 公司资料分配测后改单): 多附件打包下载 —— 按 biz 委托域 SPI
     *  (行定位/会话闸/zip 组装全在域内, 照 SettleBillDocController 二进制流先例);
     *  biz 无登记实现 → AUTH-403; 失败折业务码信封照 download 先例 */
    @Operation(summary = "按域打包下载附件 (zip 流式)")
    @GetMapping("/zip")
    public ResponseEntity<StreamingResponseBody> zip(@RequestParam(FileConstants.PARAM_BIZ) String biz,
            @RequestParam(FileConstants.PARAM_ID) String id) {
        for (FileBizZipSource source : bizZipSources) {
            if (source.biz().equals(biz)) {
                return source.zip(id);
            }
        }
        throw CommonErrorCode.FORBIDDEN.of();
    }

    /** 上传方法内分闸点集 (KB5): biz=kbfile → kbfile.upload 单点; biz=approval 不在本口
     *  (走 /upload-approval, 上方法内已拦); 其余值 → 各域点任一 (行为零变化)。
     *  静态挂点并集只保证「至少持一域点」, 精判在方法内防串域 */
    private static String[] uploadPoints(String biz) {
        if (FileConstants.BIZ_KBFILE.equals(biz)) {
            return new String[]{FileConstants.KBFILE_UPLOAD_POINT};
        }
        return FileConstants.BIZ_POINTS.values().toArray(new String[0]);
    }

    /** 下载/预览归属闸 (KB5 扩域 + 2026-12-15 分配闸): 首段有 SPI 登记 → 委托域闸
     *  (kbfile = KbFileAssignGate 下载分配); approval 首段 = 登录即可读 (2026-10-29 指派即授权:
     *  申请人/审批人/抄送人都开得了, 相关性闸在审批详情 APR-1060); report 首段 = 登录即可读
     *  (V203 全员填报, 相关人 = 提交人与汇报对象, 相关性闸在工作汇报读键);
     *  其余域 = 该域单点; 缺关联 = 任一上传点兜底 */
    private boolean readAllowed(String path) {
        String biz = bizOf(path);
        for (FileBizReadGate bizGate : bizReadGates) {
            if (bizGate.biz().equals(biz)) {
                return bizGate.allows(path);
            }
        }
        if (FileConstants.BIZ_KBFILE.equals(biz)) {
            // kbfile 走到这里 = SPI 未注册 (切片测试上下文), 保 Q6 旧语义; 生产恒有 KbFileAssignGate
            return true;
        }
        if (FileConstants.BIZ_APPROVAL.equals(biz) || FileConstants.BIZ_REPORT.equals(biz)) {
            // ADR 0023: 审批与工作汇报未命中 SPI 时默认 fail-closed
            return false;
        }
        return gate.holds(requiredPoints(path));
    }

    /** 归属闸点集: 首段在 kbfile/approval/report = 登录即可读 (readAllowed 早退, 不到这里);
     *  其余域 = 该域单点; 缺关联 = 任一上传点兜底 */
    private static String[] requiredPoints(String path) {
        String point = FileConstants.BIZ_POINTS.get(bizOf(path));
        return point != null ? new String[]{point}
                : FileConstants.BIZ_POINTS.values().toArray(new String[0]);
    }

    /** 关联域 = 路径首段 (store 生成形状 {@code <biz>/...}); null = 缺关联 → 走挂点兜底 */
    private static String bizOf(String path) {
        if (path == null) {
            return null;
        }
        int slash = path.indexOf(FileConstants.SEP_PATH);
        return slash < 0 ? null : path.substring(0, slash);
    }
}

package com.jc.oa.kbfile.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.dto.KbDirAddRequest;
import com.jc.oa.kbfile.dto.KbDirClearPwdRequest;
import com.jc.oa.kbfile.dto.KbDirFileAddRequest;
import com.jc.oa.kbfile.dto.KbDirFileRemoveRequest;
import com.jc.oa.kbfile.dto.KbDirRemoveRequest;
import com.jc.oa.kbfile.dto.KbDirRenameRequest;
import com.jc.oa.kbfile.dto.KbDirSetPwdRequest;
import com.jc.oa.kbfile.dto.KbDirUnlockRequest;
import com.jc.oa.kbfile.dto.KbDirView;
import com.jc.oa.kbfile.service.KbDirWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公司资料树写端点 (任务计划 2026-12-16 S1 目录三写 + S2 文件两写) —— /api/kbfile 五动作:
 * dir-add (新增目录/子目录) / dir-rename (重命名) / dir-remove (删除目录) /
 * tree-file-add (登记文件) / tree-file-remove (删除文件, 双语义)。
 * 目录增删改名+传文件复用 {@code act:kbfile.upload} 一把锁 (与分配刀宽口径一致, 用户拍板不新造 act 点)。
 *
 * <p>返回体一律「写后的整棵树」(与 kbfiletree 读键 rows 逐字同形), 前端拿它原地覆写整键
 * (照 ExpWriteController 先例)。HTTP 恒 200, 业务失败走 envelope code (KBF-0006~0021);
 * 无 upload 点账号由 WriteGateInterceptor 静态闸 HTTP 403。</p>
 *
 * <p>tree-file-remove 不挂 @RequiresPoint —— 注解是静态闸, WriteGateInterceptor 按 URI 查
 * writeAcl 会把「删自己传的」先拦死 (双语义走不到方法内动态判); 照 KbFileWriteController#delete
 * 「删自己无需点/删他人要 deleteAny」先例走 NO_GATE_PATHS (生成器) +
 * WRITE_ENDPOINT_ALLOWLIST (ArchUnit) 双登记, 权限判定在
 * {@link KbDirWriteService#fileRemove} 委托 KbTreeValidator 动态判 (PointGate.holds),
 * 双语义都不满足 → AUTH-403。上传本体 (multipart 落盘) 归 FileController 既有通道
 * (biz=kbfile 复用), tree-file-add 只收落盘后的元数据数组。</p>
 *
 * <p>根目录密码三端点 (2026-12-17 追加) 同走双登记: dir-set-pwd / dir-clear-pwd
 * (创建人或 admin 动态判, 非按功能点) 与 dir-unlock (登录即可 + 拒 supplier), 均无静态
 * @RequiresPoint; 判定在 KbDirWriteService/KbTreeValidator/KbDirLockService。</p>
 */
@Tag(name = "云盘", description = "公司资料目录树 (写; 2026-12-22 改名)")
@RestController
@RequestMapping("/api/kbfile")
@RequiredArgsConstructor
public class KbTreeWriteController {

    private final KbDirWriteService writeService;

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/dir-add")
    @Operation(summary = "新增目录/子目录",
            description = "parentId 空 = 根目录, 非空须存在 (KBF-0009); name 必填 ≤100, "
                    + "同层重名拒 (KBF-0008, 并发窗撞库侧唯一折同句); 返回写后整树")
    public ApiResult<List<KbDirView>> dirAdd(@RequestBody KbDirAddRequest req) {
        return ApiResult.ok(writeService.dirAdd(req));
    }

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/dir-rename")
    @Operation(summary = "目录重命名",
            description = "parentId 不变 (无移动语义); name 必填 ≤100, 同层重名拒 (排除自身); 返回写后整树")
    public ApiResult<List<KbDirView>> dirRename(@RequestBody KbDirRenameRequest req) {
        return ApiResult.ok(writeService.dirRename(req));
    }

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/dir-remove")
    @Operation(summary = "删除目录",
            description = "子树内有文件拒删带数量 (KBF-0010, 零副作用); "
                    + "子树全空则空目录子树连带物理删 (kb_dir 无 deleted 列); 返回写后整树")
    public ApiResult<List<KbDirView>> dirRemove(@RequestBody KbDirRemoveRequest req) {
        return ApiResult.ok(writeService.dirRemove(req));
    }

    @RequiresPoint(KbFileConstants.UPLOAD_POINT)
    @PostMapping("/tree-file-add")
    @Operation(summary = "登记文件到目录",
            description = "dirId 须存在 (KBF-0009); files = 上传通道落盘后的元数据数组 "
                    + "[{path,name,size,type}], 一文件一行 (name = 原文件名 ≤255, KBF-0012); "
                    + "空数组拒 (KBF-0013), path/name 残缺拒 (KBF-0014); 返回写后整树")
    public ApiResult<List<KbDirView>> treeFileAdd(@RequestBody KbDirFileAddRequest req) {
        return ApiResult.ok(writeService.fileAdd(req));
    }

    @PostMapping("/tree-file-remove")
    @Operation(summary = "删除目录文件 (双语义物理删)",
            description = "删自己的 (created_by = 当前用户) 无需权限点; "
                    + "删别人的要求 kbfile.deleteAny; 双语义都不满足 → AUTH-403。"
                    + "物理删行 + 删落盘文件 (盘失败 log 不阻断); 返回写后整树")
    public ApiResult<List<KbDirView>> treeFileRemove(@RequestBody KbDirFileRemoveRequest req) {
        return ApiResult.ok(writeService.fileRemove(req));
    }

    @PostMapping("/dir-set-pwd")
    @Operation(summary = "设置/修改根目录密码",
            description = "仅根目录 (子目录拒 KBF-0017); 目录创建人或 admin 可操作 (否则 AUTH-403, 无需旧密码); "
                    + "密码 4–20 位任意字符 (空 KBF-0018 / 长度 KBF-0019); 返回写后整树")
    public ApiResult<List<KbDirView>> dirSetPwd(@RequestBody KbDirSetPwdRequest req) {
        return ApiResult.ok(writeService.dirSetPwd(req));
    }

    @PostMapping("/dir-clear-pwd")
    @Operation(summary = "清除根目录密码",
            description = "仅根目录; 目录创建人或 admin 可操作 (否则 AUTH-403); 清除后回无密码全员可见; 返回整树")
    public ApiResult<List<KbDirView>> dirClearPwd(@RequestBody KbDirClearPwdRequest req) {
        return ApiResult.ok(writeService.dirClearPwd(req));
    }

    @PostMapping("/dir-unlock")
    @Operation(summary = "输入密码解锁目录",
            description = "任意登录内部用户 (supplier 拒 AUTH-403); 校验目录密码 (错 KBF-0020) 通过后当前登录"
                    + "会话内解锁该根目录子树查看/下载; 无密码目录 no-op 成功; 返回解锁后整树")
    public ApiResult<List<KbDirView>> dirUnlock(@RequestBody KbDirUnlockRequest req) {
        return ApiResult.ok(writeService.dirUnlock(req));
    }
}
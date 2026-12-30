package com.jc.oa.common.web;

import com.jc.oa.common.bootstrap.DirectorySource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/directory — 全员通讯录独立读端点 (B1a bootstrap 退役基建: 顶层 directory 键出独立口,
 * 前端 {@code ensureDirectory} 的未来换水点)。
 *
 * <p>数据通道 {@link DirectorySource} 原样直出, 不吃 ReadGate 壳: directory 是全员同形下发、
 * 不进收窄链的定案 (接口 javadoc), 无行裁语义也无 fieldAcl 登记键, 套
 * {@code {rows, hiddenColumns}} 壳是恒空死重 —— 前端消费的正是裸数组 (ArchUnit 豁免登记有据)。</p>
 */
@Tag(name = "框架", description = "全员通讯录")
@RestController
@RequestMapping("/api")
public class DirectoryController {

    private final DirectorySource directory;

    public DirectoryController(DirectorySource directory) {
        this.directory = directory;
    }

    @GetMapping("/directory")
    @Operation(summary = "全员通讯录",
            description = "启用内部账号, 登录会话同形下发 (username ASC); 不设权限点 (AcctReadController 先例: 全员只读参考数据)")
    public ApiResult<List<DirectorySource.Row>> directory() {
        return ApiResult.ok(directory.rows());
    }
}

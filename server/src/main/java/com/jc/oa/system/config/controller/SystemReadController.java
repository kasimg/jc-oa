package com.jc.oa.system.config.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.system.config.dto.ChannelsReadResult;
import com.jc.oa.system.config.dto.ConfigReadResult;
import com.jc.oa.system.config.dto.DictTypesReadResult;
import com.jc.oa.system.config.dto.SystemDictReadResult;
import com.jc.oa.system.config.service.ChannelService;
import com.jc.oa.system.config.service.ConfigService;
import com.jc.oa.system.config.service.DictService;
import com.jc.oa.system.config.service.DictTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统配置域读端点 (B9a, bootstrap 退役): GET /api/DICT、/api/dictTypes、/api/channels、/api/config
 * —— 键名 = readKey = 现 policy 键, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns};
 * 数据源与 SystemReadController 同源四服务 同四服务 (B1a 两口一源先例, B9b 聚合退役后为唯一读轨),
 *四键 scope=all readRoles=* 全量直发无行裁;
 * supplier 身份聚合语义 (DICT 整键直发 / 其余三键整键不发) 由 narrowOne 同内核自动继承。
 * Q-C 零落点: 字典/配置本身就是全站显示源, 无跨域显示键; 行包拆分仅 channels 砍 id 一枚
 * 零消费死键, DICT/config 复合键非行集 (costHook 先例)。
 */
@Tag(name = "系统配置", description = "字典 / 字典类型 / 渠道 / 系统参数读端点 (B9a bootstrap 退役)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SystemReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final DictService dictService;
    private final DictTypeService dictTypeService;
    private final ChannelService channelService;
    private final ConfigService configService;

    @GetMapping("/DICT")
    @Operation(summary = "字典映射复合键",
            description = "ReadGate 过闸 (scope=all 全量直发); 复合键非行集, rows 装 {字典编码: 枚举数组} "
                    + "映射单对象 (含派生键 tagVals/payerInfo/payer; costHook 壳形先例)")
    public ApiResult<SystemDictReadResult> dict() {
        return ApiResult.ok(gate.page(BootstrapKeys.DICT,
                dictService.snapshot(), roles.current(), SystemDictReadResult::new));
    }

    @GetMapping("/dictTypes")
    @Operation(summary = "字典类型目录行集",
            description = "ReadGate 过闸 (scope=all 全量直发); id ASC; 行 2 键全活零可砍直发 "
                    + "(前端 DICT_ROWS 常量外新建类型补行)")
    public ApiResult<DictTypesReadResult> dictTypes() {
        return ApiResult.ok(gate.page(BootstrapKeys.DICT_TYPES,
                dictTypeService.typeCatalog(), roles.current(), DictTypesReadResult::new));
    }

    @GetMapping("/channels")
    @Operation(summary = "消息渠道行集",
            description = "ReadGate 过闸 (scope=all 全量直发); id ASC; 行包 4 活键 (id 零消费死键砍除, "
                    + "写链按名称定位; 聚合/写回读 ChannelView 全量两包有意不同不对拍)")
    public ApiResult<ChannelsReadResult> channels() {
        return ApiResult.ok(gate.page(BootstrapKeys.CHANNELS,
                channelService.rowViews(), roles.current(), ChannelsReadResult::new));
    }

    @GetMapping("/config")
    @Operation(summary = "系统参数复合键",
            description = "ReadGate 过闸 (scope=all 全量直发); 复合键非行集, rows 装 sys_config 全表 "
                    + "key→value 单对象 (costHook 壳形先例) + param.* 业务参数白名单 (值为数字)")
    public ApiResult<ConfigReadResult> config() {
        return ApiResult.ok(gate.page(BootstrapKeys.CONFIG,
                configService.snapshot(), roles.current(), ConfigReadResult::new));
    }
}

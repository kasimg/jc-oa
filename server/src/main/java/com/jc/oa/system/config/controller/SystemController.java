package com.jc.oa.system.config.controller;

import com.jc.oa.system.SystemConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.system.config.dto.ChannelCreateRequest;
import com.jc.oa.system.config.dto.ChannelView;
import com.jc.oa.system.config.dto.ChannelToggleRequest;
import com.jc.oa.system.config.dto.DictView;
import com.jc.oa.system.config.dto.DictAppendRequest;
import com.jc.oa.system.config.dto.DictSaveRequest;
import com.jc.oa.system.config.dto.DictTypeCreateRequest;
import com.jc.oa.system.config.dto.DictTypeRenameRequest;
import com.jc.oa.system.config.dto.DictTypeView;
import com.jc.oa.system.config.dto.PayerSaveRequest;
import com.jc.oa.system.config.dto.PayerView;
import com.jc.oa.system.config.dto.CheckinLivenessRequest;
import com.jc.oa.system.config.dto.CheckinLocationProviderRequest;
import com.jc.oa.system.config.dto.CheckinPhotoRequest;
import com.jc.oa.system.config.dto.CheckinSuspiciousNotifyRequest;
import com.jc.oa.system.config.dto.DemandDefaultHandlerRequest;
import com.jc.oa.system.config.dto.PatchCardCurrentMonthRequest;
import com.jc.oa.system.config.dto.PatchCardDaysRequest;
import com.jc.oa.system.config.dto.PayTimingRequest;
import com.jc.oa.system.config.dto.TagGroupView;
import com.jc.oa.system.config.dto.TagSaveRequest;
import com.jc.oa.system.config.service.ChannelService;
import com.jc.oa.system.config.service.ConfigService;
import com.jc.oa.system.config.service.DictService;
import com.jc.oa.system.config.service.DictWriteService;
import com.jc.oa.system.config.service.DictTypeService;
import com.jc.oa.system.config.service.PayerService;
import com.jc.oa.system.config.service.TagService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统配置写端点 (POST /api/system/&lt;action&gt;, 动作名对齐前端 src/data/system.ts 函数签名)。
 *
 * <p>路由前缀 /api/system/** 归 D-sys (系统配置 4 页签); 系统管理 (账号/角色) 属 D-auth,
 * 不复用本前缀。自定义工作流页签只读 → 无对应端点 (契约 §2)。</p>
 */
@Tag(name = "系统配置", description = "字典维护 / 标签 / 打款公司 / 付款时机 / 推送渠道")
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class SystemController {

    private final DictService dictService;
    private final DictWriteService dictWriteService;
    private final DictTypeService dictTypeService;
    private final ChannelService channelService;
    private final ConfigService configService;
    private final TagService tagService;
    private final PayerService payerService;

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/dictSave")
    @Operation(summary = "保存字典枚举值",
            description = "全量覆写语义; codes=下标对齐英文标识一律落 dict_code (可缺省=按同 label 保留); dict_value 不再从请求收 (同 label 保留);"
                    + " 响应带回行 rows。keyed 字典带 ids (S2b) 走行级 diff: 命中 UPDATE 保行 id / 无 id INSERT / 缺行 DELETE; ids 缺省=覆写兼容窗口")
    public ApiResult<DictView> dictSave(@Valid @RequestBody DictSaveRequest req) {
        return ApiResult.ok(dictWriteService.saveValues(req.code(), req.values(), req.codes(), req.ids()));
    }

    // 闸 = dict.add ∨ dict (2026-11-10 对齐口径): 三期文档与前端 hasAnyPoint 本就是 ∨, 单 dict.add 是
    // 偏离方; 持 dict 者抽屉本可全量覆写新增, 快捷入口不构成实质扩权 (web/app 按钮闸零改动对齐)
    @RequiresPoint({SystemConstants.DICT_ADD, SystemConstants.DICT})
    @PostMapping("/dictAppend")
    @Operation(summary = "字典项快捷新增 (快捷入口)",
            description = "plain / tag_ 前缀 (tag_project) 尾插一条走覆写轨写回 (标识可选);"
                    + " keyed (assetOrg/assetCat) INSERT-only 存量行 id 一律不动, 英文标识必填;"
                    + " 只改叫法型 (payWay) / 打款公司轨拒。响应回全行 rows")
    public ApiResult<DictView> dictAppend(@Valid @RequestBody DictAppendRequest req) {
        return ApiResult.ok(dictWriteService.appendValue(req.code(), req.label(), req.ident()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/dictTypeSave")
    @Operation(summary = "新建字典类型", description = "编码字母开头全表唯一; tag_ 前缀保留给标签轨; 挂现成 dict 写点 (V5 种子不新增)")
    public ApiResult<DictView> dictTypeSave(@Valid @RequestBody DictTypeCreateRequest req) {
        return ApiResult.ok(dictTypeService.createType(req.dictName(), req.dictType()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/dictTypeRename")
    @Operation(summary = "字典类型改名", description = "只改显示名, 编码冻结 (字典项/审批控件/业务单据全引编码); tag_ 前缀拒")
    public ApiResult<DictTypeView> dictTypeRename(@Valid @RequestBody DictTypeRenameRequest req) {
        return ApiResult.ok(dictTypeService.renameType(req.dictType(), req.dictName()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/tagSave")
    @Operation(summary = "保存标签分类", description = "按分类显示名定位 tag_ 前缀字典; 全量覆写并保留标识符")
    public ApiResult<TagGroupView> tagSave(@Valid @RequestBody TagSaveRequest req) {
        return ApiResult.ok(tagService.save(req.cat(), req.values()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/payerSave")
    @Operation(summary = "新增或编辑打款公司", description = "一行 = payer 字典一行; 全称/地址/电话落 ext_json; was 留空即新增")
    public ApiResult<List<PayerView>> payerSave(@Valid @RequestBody PayerSaveRequest req) {
        return ApiResult.ok(payerService.save(req));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/payTimingSave")
    @Operation(summary = "维护付款时机·期望完成日", description = "落 sys_config (settle.expected_day); 1~31 服务端二次校验")
    public ApiResult<Integer> payTimingSave(@Valid @RequestBody PayTimingRequest req) {
        return ApiResult.ok(configService.savePayTiming(req.day()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/checkinPhotoSave")
    @Operation(summary = "维护打卡需拍照开关", description = "落 sys_config (checkin.photo_required); 免重启, App 经 /checkin/self 感知; 外勤必拍不受开关影响")
    public ApiResult<Boolean> checkinPhotoSave(@Valid @RequestBody CheckinPhotoRequest req) {
        return ApiResult.ok(configService.saveCheckinPhoto(req.required()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/checkinLivenessSave")
    @Operation(summary = "维护打卡需活体开关", description = "落 sys_config (checkin.liveness_required); 免重启, 关=跳过活体段; 活体仍依赖人脸通道")
    public ApiResult<Boolean> checkinLivenessSave(@Valid @RequestBody CheckinLivenessRequest req) {
        return ApiResult.ok(configService.saveCheckinLiveness(req.required()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/checkinLocationProviderSave")
    @Operation(summary = "维护打卡定位方式", description = "落 sys_config (checkin.location_provider); amap=高德定位 / system=手机定位; 免重启, App 经 /checkin/self 感知")
    public ApiResult<String> checkinLocationProviderSave(@Valid @RequestBody CheckinLocationProviderRequest req) {
        return ApiResult.ok(configService.saveCheckinLocationProvider(req.provider()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/checkinSuspiciousNotifySave")
    @Operation(summary = "维护可疑打卡通知接收人", description = "落 sys_config (checkin.suspicious_notify_users); 空表=清空, 发送时回落人事 hr 角色启用账号; ≤20 且逐个须为启用内部账号; 免重启")
    public ApiResult<List<String>> checkinSuspiciousNotifySave(@Valid @RequestBody CheckinSuspiciousNotifyRequest req) {
        return ApiResult.ok(configService.saveCheckinSuspiciousNotify(req.userIds()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/patchCardDaysSave")
    @Operation(summary = "维护补卡时限天数", description = "落 sys_config (attendance.patch_card_days); 全局默认 7, 考勤组级可补天数优先; 0=仅当天; ≥0 服务端二次校验; 免重启")
    public ApiResult<Integer> patchCardDaysSave(@Valid @RequestBody PatchCardDaysRequest req) {
        return ApiResult.ok(configService.savePatchCardDays(req.days()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/patchCardCurrentMonthSave")
    @Operation(summary = "维护补卡仅限当月开关", description = "落 sys_config (attendance.patch_card_current_month_only); 开=补卡日期须与今天同自然月 (APR-1151); 免重启")
    public ApiResult<Boolean> patchCardCurrentMonthSave(@Valid @RequestBody PatchCardCurrentMonthRequest req) {
        return ApiResult.ok(configService.savePatchCardCurrentMonth(req.required()));
    }

    @RequiresPoint(SystemConstants.DICT)
    @PostMapping("/demandDefaultHandlerSave")
    @Operation(summary = "维护需求默认受理人", description = "落 sys_config (demand.default_handler_id); 目标须为启用状态的管理员账号 (否则 SYS-0068); 免重启")
    public ApiResult<String> demandDefaultHandlerSave(@Valid @RequestBody DemandDefaultHandlerRequest req) {
        return ApiResult.ok(configService.saveDemandDefaultHandler(req.userId()));
    }

    @RequiresPoint(SystemConstants.CHANNEL_POINT)
    @PostMapping("/channelToggle")
    @Operation(summary = "渠道启停", description = "按名称取反; 内置渠道不可停用")
    public ApiResult<ChannelView> channelToggle(@Valid @RequestBody ChannelToggleRequest req) {
        return ApiResult.ok(channelService.toggle(req.name()));
    }

    @RequiresPoint(SystemConstants.CHANNEL_POINT)
    @PostMapping("/channelCreate")
    @Operation(summary = "新增渠道", description = "名称查重; 类型限 Webhook/SMTP/企微应用/内置")
    public ApiResult<ChannelView> channelCreate(@Valid @RequestBody ChannelCreateRequest req) {
        return ApiResult.ok(channelService.create(req));
    }
}

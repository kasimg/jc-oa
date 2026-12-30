package com.jc.oa.asset.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.firstNonBlank;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.asset.entity.AssetRepairEntity;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.enums.AssetKindEnum;
import com.jc.oa.asset.factory.AssetFactory;
import com.jc.oa.asset.mapper.AssetLogMapper;
import com.jc.oa.asset.mapper.AssetRepairMapper;
import com.jc.oa.asset.mapping.AssetMapping;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资产五型审批通过回写监听器 (V168, 刀B 资产单迁 approval): 平移 flow 钩子
 * AssetFlowHook「查台账 → 状态守卫 → 落流转」三步语义, 载荷换轨
 * flow_instance.data 快照 → hros_approval_form.ext (键名共用 FIELD_*, 发起侧拼同键)。
 * 分型: 40 领用 (刀5 表单改版: ext.lines 多行逐行落流转, 兼容旧 ext.asset 单键; 数量
 * 仅单据记录不拆流转) / 41 租借 (=领用+预计归还日期 req) / 42 归还 / 43 维修 (两写:
 * 送修流转 + asset_repair 一行, 维修记录唯一写入口) / 44 报废 (scrapOn 坏值拒)。
 * rejected 零副作用 (SPI onRejected 默认空, 与 flow 钩子 approved-only seed 语义平移一致)。
 *
 * <p>依赖方向 asset→approval 单向 (只 import 事件 record 与回写 SPI, 照 attendance 回写先例,
 * 禁注入 approval mapper)。事件订阅统一在 approval 域 {@code ApprovalWritebackNotifier}
 * (2026-11-03 表单回写策略化刀, 本类改实现 {@link ApprovalWritebackHandler} 注册承接 40~44):
 * BEFORE_COMMIT 同事务语义不变 —— 守卫不过 (AST-0021) / 资产不在台账 (AST-0020) /
 * 坏日期 (AST-0022) 抛 BizException → 审批整体回滚。驳回零副作用 (SPI onRejected 默认空)。
 * who = 发起时显示名快照 (事件 applicantName; 领用人=发起人, D5 取消代提语义不变)。</p>
 */
@Slf4j
@Component
@Transactional
@RequiredArgsConstructor
public class AssetApprovalWriteBackNotifier implements ApprovalWritebackHandler {

    private final AssetQueryService queryService;
    private final AssetLogMapper logMapper;
    private final AssetRepairMapper repairMapper;
    private final AssetFactory factory;
    private final AssetScopeValidator scopeValidator;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.ASSET_ISSUE.code(), ApprovalTypeEnum.ASSET_LOAN.code(),
                ApprovalTypeEnum.ASSET_RETURN.code(), ApprovalTypeEnum.ASSET_REPAIR.code(),
                ApprovalTypeEnum.ASSET_SCRAP.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        AssetKindEnum kind = kindOf(event.formType());
        if (kind == null) {
            return;
        }
        Map<String, Object> ext = event.ext() == null ? Map.of() : OaJsonb.readMap(event.ext());
        // 领用 (刀5 表单改版): ext.lines 多行逐行落流转 (兼容旧 ext.asset 单键折一行);
        // 数量仅单据记录不拆流转 —— qty>1 该资产仍 1 条 (一物一码不动)
        if (ApprovalTypeEnum.ofCode(event.formType()) == ApprovalTypeEnum.ASSET_ISSUE) {
            postIssueLines(event, kind, ext);
            return;
        }
        AssetItemEntity asset = requireAsset(field(ext, AssetConstants.FIELD_ASSET));
        String status = AssetMapping.statusOf(logsOf(asset.getCode()));
        if (!kind.allowedFrom(status)) {
            throw AssetErrorCode.HOOK_STATE.of(displayLabel(asset), status, kind.text());
        }
        post(event, kind, ext, asset);
        log.info(AssetConstants.LOG_APPROVAL_POSTED, event.formId(), asset.getCode(), kind.text());
    }

    /**
     * 领用逐行落账 (BEFORE_COMMIT 同事务, 全成全败): 旧 ext.asset 单键折一行照旧落账链
     * (note = 用途+来源, 存量在途单不断链); 新形状 ext.lines 逐行独立「查台账 → 状态守卫 →
     * 落流转」(同资产两行, 第二行被首行新流转推离闲置即 HOOK_STATE 拒, 与一物一码一致);
     * 行号无关 note (领用用途字段已随改版移除 → 空串, 与旧单用途空同形)。
     */
    private void postIssueLines(ApprovalApprovedInput event, AssetKindEnum kind,
            Map<String, Object> ext) {
        String srcInst = String.valueOf(event.formId());
        String legacy = OaTexts.trim(OaTexts.text(ext.get(AssetConstants.FIELD_ASSET)));
        if (!legacy.isEmpty()) {
            postIssueOne(event, kind, legacy,
                    noteOf(ApprovalTypeEnum.ASSET_ISSUE, ext, srcInst), srcInst);
            return;
        }
        for (String code : issueCodesOf(ext)) {
            postIssueOne(event, kind, code, EMPTY, srcInst);
        }
    }

    /** 领用单行落账 (两种形状共用: 守卫不过/资产不在台账 → 抛 BizException 整单回滚) */
    private void postIssueOne(ApprovalApprovedInput event, AssetKindEnum kind, String code,
            String note, String srcInst) {
        AssetItemEntity asset = requireAsset(code);
        scopeValidator.checkVisible(text(asset.getOrg())); // 数据范围覆盖闸 (审批人范围外资产拒 AST-0036, 审批整体回滚)
        String status = AssetMapping.statusOf(logsOf(asset.getCode()));
        if (!kind.allowedFrom(status)) {
            throw AssetErrorCode.HOOK_STATE.of(displayLabel(asset), status, kind.text());
        }
        logMapper.insert(factory.log(asset.getCode(), kind.code(), event.applicantName(),
                note, AssetConstants.APPROVAL_OPERATOR, OaTime.now(), null, srcInst));
        log.info(AssetConstants.LOG_APPROVAL_POSTED, event.formId(), asset.getCode(), kind.text());
    }

    /**
     * 领用行资产编号集 (新形状): ext.lines[{k,rows[{asset,...}]}] 拍平各行 asset 键;
     * 旧行状/两无 = 空 (调用方 legacy 先行, 空 code 由 requireAsset 指名拒 AST-0020)。
     * 读键用本域 AssetConstants 同字面常量 (跨域 import 纪律禁反向依赖 approval 常量类,
     * 同值由 ApprovalAssetIssueLinesFlowTest 钉)。
     */
    private static List<String> issueCodesOf(Map<String, Object> ext) {
        List<String> codes = new ArrayList<>();
        Object lines = ext.get(AssetConstants.ISSUE_EXT_KEY_LINES);
        if (lines instanceof List<?> blocks) {
            for (Object block : blocks) {
                if (block instanceof Map<?, ?> entry
                        && entry.get(AssetConstants.ISSUE_LINES_KEY_ROWS) instanceof List<?> rows) {
                    for (Object row : rows) {
                        if (row instanceof Map<?, ?> cells) {
                            String code = OaTexts.trim(OaTexts.text(
                                    cells.get(AssetConstants.FIELD_ASSET)));
                            codes.add(code);
                        }
                    }
                }
            }
        }
        return codes;
    }

    /** 单据落账 (领用/租借/归还 = 一条流转; 维修两写; 报废先校 scrapOn) */
    private void post(ApprovalApprovedInput event, AssetKindEnum kind,
            Map<String, Object> ext, AssetItemEntity asset) {
        scopeValidator.checkVisible(text(asset.getOrg())); // 数据范围覆盖闸 (审批人范围外资产拒 AST-0036, 审批整体回滚)
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(event.formType());
        String srcInst = String.valueOf(event.formId());
        LocalDate dueOn = type == ApprovalTypeEnum.ASSET_LOAN
                ? dateField(ext, AssetConstants.FIELD_DUE_ON, AssetConstants.LABEL_DUE_ON) : null;
        if (type == ApprovalTypeEnum.ASSET_SCRAP) {
            // 报废日期仅校验不落账 (asset_log 无业务时间列; 坏值照 AST-0022 拒, 与 flow 钩子同闸)
            dateField(ext, AssetConstants.FIELD_SCRAP_ON, AssetConstants.LABEL_SCRAP_ON);
        }
        logMapper.insert(factory.log(asset.getCode(), kind.code(), event.applicantName(),
                noteOf(type, ext, srcInst), AssetConstants.APPROVAL_OPERATOR, OaTime.now(),
                dueOn, srcInst));
        if (type == ApprovalTypeEnum.ASSET_REPAIR) {
            insertRepair(ext, asset, srcInst);
        }
    }

    /** note 分型 (与 flow 钩子逐型同义, 单号位换成审批单 formId): 领用=用途+来源
     *  (用途空→空) / 租借=空 (due_on 列已承载差异) / 归还=说明+来源 (说明空→只落来源) /
     *  维修=故障描述 / 报废=报废原因 */
    private static String noteOf(ApprovalTypeEnum type, Map<String, Object> ext, String srcInst) {
        return switch (type) {
            case ASSET_ISSUE -> noteWithSource(field(ext, AssetConstants.FIELD_USE), srcInst, false);
            case ASSET_RETURN -> noteWithSource(field(ext, AssetConstants.NOTE), srcInst, true);
            case ASSET_REPAIR -> field(ext, AssetConstants.FIELD_FAULT);
            case ASSET_SCRAP -> field(ext, AssetConstants.FIELD_REASON);
            default -> EMPTY;
        };
    }

    /** 第二写: 维修记录一行 (送修日 req 字段防御兜底按审批当天; fee/vendor 可选空 = null 不落) */
    private void insertRepair(Map<String, Object> ext, AssetItemEntity asset, String srcInst) {
        AssetRepairEntity row = new AssetRepairEntity();
        LocalDate sent = dateField(ext, AssetConstants.FIELD_SENT_ON, AssetConstants.LABEL_SENT_ON);
        row.setAssetCode(asset.getCode());
        row.setSentAt(sent == null ? OaTime.today() : sent);
        row.setVendor(firstNonBlank(field(ext, AssetConstants.FIELD_VENDOR), null));
        row.setFee(moneyField(ext, AssetConstants.FIELD_FEE));
        row.setState(AssetConstants.REPAIR_STATE_OPEN);
        row.setNote(field(ext, AssetConstants.FIELD_FAULT));
        row.setSrcInst(srcInst);
        repairMapper.insert(row);
    }

    /** formType → 落账动作 (40/41 同落领用, 差在 due_on; 非资产五型 null 不消费) */
    private static AssetKindEnum kindOf(Integer formType) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(formType);
        if (type == null) {
            return null;
        }
        return switch (type) {
            case ASSET_ISSUE, ASSET_LOAN -> AssetKindEnum.ISSUE;
            case ASSET_RETURN -> AssetKindEnum.RETURN;
            case ASSET_REPAIR -> AssetKindEnum.REPAIR;
            case ASSET_SCRAP -> AssetKindEnum.SCRAP;
            default -> null;
        };
    }

    /** 「{用途|说明}（审批单 #{formId}）」; 主体空时归还退回只落来源 (归还无其他业务字段) */
    private static String noteWithSource(String body, String srcInst, boolean fallbackToSource) {
        return hasText(body) ? String.format(AssetConstants.FMT_APPROVAL_NOTE, body, srcInst)
                : (fallbackToSource ? srcInst : EMPTY);
    }

    /** 台账定位 (软删行 @TableLogic 自动挡); 不在 → AST-0020 指名拒 */
    private AssetItemEntity requireAsset(String code) {
        AssetItemEntity asset = queryService.liveByCode(code);
        if (asset == null) {
            throw AssetErrorCode.HOOK_NO_ASSET.of(code);
        }
        return asset;
    }

    /** 该资产全部流转日志 (id ASC = 状态现算的次序前提) */
    private List<AssetLogEntity> logsOf(String code) {
        return logMapper.selectList(Wrappers.<AssetLogEntity>lambdaQuery()
                .eq(AssetLogEntity::getAssetCode, code)
                .orderByAsc(AssetLogEntity::getId));
    }

    /** 展示名: 名称空退编号 (AssetWriteService 同款) */
    private static String displayLabel(AssetItemEntity row) {
        String name = OaTexts.trim(row.getName());
        return name.isEmpty() ? text(row.getCode()) : name;
    }

    /** ext 字段取值 (trim; 缺键空串) */
    private static String field(Map<String, Object> ext, String key) {
        return OaTexts.trim(text(ext.get(key)));
    }

    /** ext 日期取值: 空 = null; 非空解析不了 = AST-0022 拒单 (不静默吞, 坏日期落账语义必漂) */
    private static LocalDate dateField(Map<String, Object> ext, String key, String label) {
        String raw = field(ext, key);
        LocalDate d = OaTime.parseDate(raw);
        if (d == null && !raw.isEmpty()) {
            throw AssetErrorCode.HOOK_DATE_BAD.of(label, raw);
        }
        return d;
    }

    /** ext 金额取值 (可选字段): 空/脏值 = null 不落 (费用预估只登记不对账, 不为它拦单) */
    private static BigDecimal moneyField(Map<String, Object> ext, String key) {
        String raw = field(ext, key);
        if (raw.isEmpty()) {
            return null;
        }
        return OaTexts.num(raw);
    }
}

package com.jc.oa.asset.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.dto.AssetImportRowView;
import com.jc.oa.asset.dto.AssetItemView;
import com.jc.oa.asset.dto.AssetLedgerView;
import com.jc.oa.asset.dto.AssetLogView;
import com.jc.oa.asset.dto.AssetRepairView;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.asset.entity.AssetRepairEntity;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import static com.jc.oa.common.base.OaTexts.outNum;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.asset.enums.AssetColumnEnum;
import com.jc.oa.asset.enums.AssetKindEnum;

/**
 * 资产域映射单源 —— kind 库值→中文、状态/持有人/在借现算:
 * 读服务与钩子/写服务共用, 与前端 {@code src/data/assets.ts} 同判据互为校验。
 *
 * <p>状态/持有人不落列, 由 asset_log 现算 (原站 assets.js 语义): 决定状态的最后一条日志
 * 跳过盘点 (核对动作不改状态); 归还/修复 = 回在库。kind 值域与登记状态机全在
 * {@link AssetKindEnum}: 维修中含盘点, 终态只剩核对。</p>
 */
public final class AssetMapping {

    private AssetMapping() {
    }

    /** kind 库值 → 中文 (null/值域外兜底「盘点」不会发生 —— CHECK 拦在库侧, 此处兜「领用」) */
    public static String kindText(Integer kind) {
        AssetKindEnum resolved = AssetKindEnum.of(kind);
        return resolved == null ? AssetKindEnum.ISSUE.text() : resolved.text();
    }

    /** 决定状态的最后一条日志 (盘点是核对动作, 不改状态, 跳过); 日志须按 id ASC 传入 */
    public static AssetLogEntity lastStateLog(List<AssetLogEntity> logsAsc) {
        AssetLogEntity last = null;
        for (AssetLogEntity log : logsAsc) {
            if (log.getKind() != null && log.getKind() != AssetKindEnum.CHECK.code()) {
                last = log;
            }
        }
        return last;
    }

    /** 状态现算 (前端 statusOf 同判据): 无日志=闲置; 领用/调拨=在用; 送修=维修中;
     */
    public static String statusOf(List<AssetLogEntity> logsAsc) {
        AssetLogEntity last = lastStateLog(logsAsc);
        AssetKindEnum kind = last == null ? null : AssetKindEnum.of(last.getKind());
        return kind == null || kind.result() == null ? AssetConstants.IDLE : kind.result();
    }

    /** 当前持有人 (前端 holderOf 同判据): 最后一条状态日志是领用/调拨则取其 who, 否则在库 */
    public static String holderOf(List<AssetLogEntity> logsAsc) {
        AssetLogEntity last = lastStateLog(logsAsc);
        AssetKindEnum kind = last == null ? null : AssetKindEnum.of(last.getKind());
        return kind != null && kind.inUse() ? text(last.getWho()) : EMPTY;
    }

    /** 在借现算 (AB3 租借口径, 前端 assetLoan 同判据互为校验): 沿日志按序扫 ——
     *  领用/调拨带 due_on = 在借 (带回该行, due_on/登记时间/领用人都在行上), 不带 =
     *  长期配发清在借; 归还/报废/丢失清; 送修/修复/盘点不清 (修着也欠着)。null = 未在借 */
    public static AssetLogEntity loanOf(List<AssetLogEntity> logsAsc) {
        AssetLogEntity loan = null;
        for (AssetLogEntity log : logsAsc) {
            Integer code = log.getKind();
            if (code == null) {
                continue;
            }
            if (code == AssetKindEnum.ISSUE.code() || code == AssetKindEnum.TRANSFER.code()) {
                loan = log.getDueOn() == null ? null : log;
            } else if (code == AssetKindEnum.RETURN.code() || code == AssetKindEnum.SCRAP.code()
                    || code == AssetKindEnum.LOST.code()) {
                loan = null;
            }
        }
        return loan;
    }

    // ---------- 视图装配 ----------

    /** 写后整键 items 段 (照前端 AssetItem 逐键; 状态/持有人由前端从 assetLogs 现算, 原站 bootstrap 不发这两键;
     *  AS6: lease 原值出键 null/false/true, leaseTo/useTo 日期段出键, warrantyTo 停止读写不出键;
     *  AB4: consumable 归一出键 null 按 FALSE —— 存量按否不回填;
     *  B8a: projectName=Q-C 项目显示格, code→name 索引由读侧装载参数化传入 (静态纯函数不做反查), 悬空回空串) */
    public static List<AssetItemView> itemViews(List<AssetItemEntity> rows, Map<String, String> prjNames) {
        return rows.stream().map(a -> new AssetItemView(
                text(a.getCode()), text(a.getName()), text(a.getOrg()), text(a.getCat()), text(a.getSn()),
                text(a.getModel()), text(a.getDept()), text(a.getProject()),
                prjNameOf(prjNames, a.getProject()), text(a.getPlace()),
                a.getBuyOn() == null ? EMPTY : a.getBuyOn().toString(), outNum(a.getPrice()),
                a.getLease(), Boolean.TRUE.equals(a.getConsumable()),
                Boolean.TRUE.equals(a.getIsPublic()),
                a.getLeaseTo() == null ? EMPTY : a.getLeaseTo().toString(),
                a.getUseTo() == null ? EMPTY : a.getUseTo().toString(),
                text(a.getNote()),
                a.getCreatedAt() == null ? EMPTY : OaTime.DATE_TIME.format(a.getCreatedAt()),
                text(a.getRecordBy()))).collect(Collectors.toList());
    }

    /** 项目 code → 显示名 (空挂/悬空回空串; B7a FinQueryService 同律) */
    private static String prjNameOf(Map<String, String> prjNames, String code) {
        String key = text(code);
        return key.isEmpty() ? EMPTY : prjNames.getOrDefault(key, EMPTY);
    }

    /** 写后整键 logs 段 (照前端 AssetLog 逐键; AB3 追加 dueOn 键, 空出 '' —— 前端缺键兜空串, 零感知兼容) */
    public static List<AssetLogView> logViews(List<AssetLogEntity> logs) {
        return logs.stream().map(log -> new AssetLogView(AssetConstants.LOG_ID_PREFIX + log.getId(), text(log.getAssetCode()),
                kindText(log.getKind()), text(log.getWho()),
                log.getCreatedAt() == null ? EMPTY : log.getCreatedAt().toLocalDate().toString(),
                text(log.getNote()), text(log.getOperatorName()),
                log.getDueOn() == null ? EMPTY : log.getDueOn().toString())).collect(Collectors.toList());
    }

    /** bootstrap assetRepairs 段 (AB2 只读面, 照前端 AssetRepairRow 逐键; 排序由读侧送修日倒序;
     *  fee null=未登记照 AssetWarnView.minQty 先例出 null, 非 0 —— 只登记不对账, 未登记≠免费) */
    public static List<AssetRepairView> repairViews(List<AssetRepairEntity> rows) {
        return rows.stream().map(r -> new AssetRepairView(r.getId(), text(r.getAssetCode()),
                r.getSentAt() == null ? EMPTY : r.getSentAt().toString(),
                text(r.getVendor()), r.getFee() == null ? null : outNum(r.getFee()),
                text(r.getState()),
                r.getDoneOn() == null ? EMPTY : r.getDoneOn().toString(),
                text(r.getNote()), text(r.getSrcInst()))).collect(Collectors.toList());
    }

    // ---------- 台账 xlsx / 预览明细 ----------

    /** 台账 xlsx 单行 (前端 exportLedgerCsv 18 列同构): 显示名解析参数化传入 (静态纯函数不做 DB 反查) ——
     *  org/cat 字典 id→中文名 (对不上回退原值, 前端 orgNameOf/catNameOf 同判据), project code→名 (空挂回
     *  「公共设备」显式值 —— CSV 出空串, xlsx 落显式); 持有人空回「在库」; 状态/持有人/起提日期现算同前端判据
     *  (2026-10-21: 持有人+起提日期随台账可导, 回导自洽 —— 起提日期 = 最早一条领用日志日, 持有人空回空串) */
    public static AssetLedgerView ledgerRow(AssetItemEntity a, List<AssetLogEntity> logsAsc,
            Map<String, String> orgLabels, Map<String, String> catLabels, Map<String, String> prjNames) {
        String orgKey = text(a.getOrg());
        String catKey = text(a.getCat());
        String prjKey = text(a.getProject());
        boolean leased = Boolean.TRUE.equals(a.getLease());
        LocalDate due = leased ? a.getLeaseTo() : a.getUseTo();
        String holder = holderOf(logsAsc);
        return new AssetLedgerView(text(a.getCode()),
                orgKey.isEmpty() ? EMPTY : orgLabels.getOrDefault(orgKey, orgKey),
                text(a.getName()),
                catKey.isEmpty() ? EMPTY : catLabels.getOrDefault(catKey, catKey),
                text(a.getModel()), text(a.getSn()),
                a.getBuyOn() == null ? EMPTY : a.getBuyOn().toString(), a.getPrice(),
                leased ? AssetConstants.LEASE_RENT : AssetConstants.LEASE_BUY,
                Boolean.TRUE.equals(a.getConsumable()) ? AssetConstants.CONSUMABLE_YES : AssetConstants.CONSUMABLE_NO,
                Boolean.TRUE.equals(a.getIsPublic()) ? AssetConstants.PUBLIC_YES : AssetConstants.PUBLIC_NO,
                due == null ? EMPTY : due.toString(),
                text(a.getPlace()), text(a.getDept()),
                prjKey.isEmpty() ? AssetConstants.PROJECT_SHARED : prjNames.getOrDefault(prjKey, prjKey),
                text(a.getNote()),
                holder.isEmpty() ? AssetConstants.HOLDER_IN_STOCK : holder,
                firstUseOf(logsAsc, holder),
                statusOf(logsAsc));
    }

    /** 起提日期现算 (前端 firstUseOf 同判据): 持有人为空 → 空串; 否则最早一条建立持有关系的
     *  「领用/调拨」日志日 (调拨单独建持有也导得出日期 —— 回导自洽, 不出现「有持有人无起提日期」的死行);
     *  logsAsc 按 id ASC, 首个命中即最早 (批量导入补记行吃的就是这条) */
    private static String firstUseOf(List<AssetLogEntity> logsAsc, String holder) {
        if (holder.isEmpty()) {
            return EMPTY;
        }
        for (AssetLogEntity log : logsAsc) {
            if (log.getKind() == null || log.getCreatedAt() == null) {
                continue;
            }
            int kind = log.getKind();
            if (kind == AssetKindEnum.ISSUE.code() || kind == AssetKindEnum.TRANSFER.code()) {
                return log.getCreatedAt().toLocalDate().toString();
            }
        }
        return EMPTY;
    }

    /** 导入预览行明细 (AssetImportRowView.detail): patch 键序「字段：值」人话串 —— 字段名走
     *  AssetColumnEnum 表头主名单源 (前端 LEDGER_CSV_COLS 同源词表), 编号/名称除外 (列已单显);
     *  org/cat/project 显示名解析参数化传入 (同 ledgerRow 律, 认不出回退原值);
     *  lease/consumable 布尔出两值词 (空行已被绑定层恒式补 false, 这里非 null) */
    public static AssetImportRowView importRowView(long lineNo, String code, String name,
            Map<String, Object> patch, Map<String, String> orgLabels, Map<String, String> catLabels,
            Map<String, String> prjNames) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> en : patch.entrySet()) {
            String key = en.getKey();
            if (AssetConstants.ID.equals(key) || AssetConstants.NAME.equals(key) || en.getValue() == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(AssetConstants.SEP_DETAIL);
            }
            sb.append(AssetColumnEnum.labelFor(key)).append(String.format(
                    AssetConstants.FMT_DETAIL_KV,
                    detailValue(key, en.getValue(), orgLabels, catLabels, prjNames)));
        }
        return new AssetImportRowView(lineNo, text(code), text(name), sb.toString());
    }

    /** 明细单值人话: 布尔出词 / 日期出 ISO / 数字 toPlainString / 三引用键解显示名, 其余 String.valueOf */
    private static String detailValue(String key, Object v, Map<String, String> orgLabels,
            Map<String, String> catLabels, Map<String, String> prjNames) {
        if (AssetConstants.LEASE.equals(key)) {
            return Boolean.TRUE.equals(v) ? AssetConstants.LEASE_RENT : AssetConstants.LEASE_BUY;
        }
        if (AssetConstants.CONSUMABLE.equals(key)) {
            return Boolean.TRUE.equals(v) ? AssetConstants.CONSUMABLE_YES : AssetConstants.CONSUMABLE_NO;
        }
        if (AssetConstants.IS_PUBLIC.equals(key)) {
            return Boolean.TRUE.equals(v) ? AssetConstants.PUBLIC_YES : AssetConstants.PUBLIC_NO;
        }
        if (AssetConstants.ORG.equals(key)) {
            return orgLabels.getOrDefault(String.valueOf(v), String.valueOf(v));
        }
        if (AssetConstants.CAT.equals(key)) {
            return catLabels.getOrDefault(String.valueOf(v), String.valueOf(v));
        }
        if (AssetConstants.PROJECT.equals(key)) {
            return prjNames.getOrDefault(String.valueOf(v), String.valueOf(v));
        }
        if (v instanceof BigDecimal n) {
            return n.toPlainString();
        }
        return String.valueOf(v);
    }
}

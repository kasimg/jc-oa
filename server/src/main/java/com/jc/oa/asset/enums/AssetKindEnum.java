package com.jc.oa.asset.enums;

import com.jc.oa.asset.AssetConstants;
import java.util.Set;

/**
 * 资产日志动作枚举: asset_log.kind 值域单点 (V23 列注释 + V35 ck_asset_log_kind)。
 * 文案、状态机 (各状态下可登记 = allowedFrom, 登记后状态 = result, 盘点 null 不改状态)、
 * 在用标志 (领用/调拨须落到人) 三合一 —— 原 KIND_TEXT / FLOW_ACTIONS / IN_USE 三表收编。
 * 与前端 {@code src/data/assets.ts} 同判据互为校验。
 */
public enum AssetKindEnum {

    /** 领用 (闲置可登记; 进在用; 须落到人) */
    ISSUE(1, "领用", AssetConstants.IDLE, AssetConstants.IN_SERVICE, true),

    /** 归还 (在用可登记; 回闲置) */
    RETURN(2, "归还", AssetConstants.IN_SERVICE, AssetConstants.IDLE, false),

    /** 调拨 (在用可登记; 仍在用换持有人) */
    TRANSFER(3, "调拨", AssetConstants.IN_SERVICE, AssetConstants.IN_SERVICE, true),

    /** 送修 (闲置/在用可登记; 进维修中) */
    REPAIR(4, "送修", Set.of(AssetConstants.IDLE, AssetConstants.IN_SERVICE),
            AssetConstants.REPAIRING, false),

    /** 修复 (维修中可登记; 回闲置) */
    FIXED(5, "修复", AssetConstants.REPAIRING, AssetConstants.IDLE, false),

    /** 报废 (非终态可登记; 进已报废) */
    SCRAP(6, "报废", Set.of(AssetConstants.IDLE, AssetConstants.IN_SERVICE, AssetConstants.REPAIRING),
            AssetConstants.SCRAPPED, false),

    /** 丢失 (非终态可登记; 进已丢失) */
    LOST(7, "丢失", Set.of(AssetConstants.IDLE, AssetConstants.IN_SERVICE, AssetConstants.REPAIRING),
            AssetConstants.LOST, false),

    /** 盘点 (核对动作不改状态; 五态全可登记 —— 前端 FLOW_ACTIONS 照抄, 含终态) */
    CHECK(8, "盘点", Set.of(AssetConstants.IDLE, AssetConstants.IN_SERVICE, AssetConstants.REPAIRING,
            AssetConstants.SCRAPPED, AssetConstants.LOST), null, false);

    private final int code;
    private final String text;
    private final Set<String> allowedFrom;
    private final String result;
    private final boolean inUse;

    AssetKindEnum(int code, String text, String allowedFrom, String result, boolean inUse) {
        this(code, text, Set.of(allowedFrom), result, inUse);
    }

    AssetKindEnum(int code, String text, Set<String> allowedFrom, String result, boolean inUse) {
        this.code = code;
        this.text = text;
        this.allowedFrom = allowedFrom;
        this.result = result;
        this.inUse = inUse;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    /** 登记后状态 (盘点 null = 不改状态) */
    public String result() {
        return result;
    }

    /** 领用/调拨 = 在用动作 (须落到人; 决定持有人现算) */
    public boolean inUse() {
        return inUse;
    }

    /** 当前状态下能不能登记 (前端 FLOW_ACTIONS 同表; 服务端兜 UI 下拉拦不住的直调) */
    public boolean allowedFrom(String status) {
        return allowedFrom.contains(status);
    }

    /** 库值反查 (null/值域外 → null, 调用方兜底; 脏数据容忍同原数组下标越界兜底) */
    public static AssetKindEnum of(Integer code) {
        if (code == null) {
            return null;
        }
        for (AssetKindEnum kind : values()) {
            if (kind.code == code) {
                return kind;
            }
        }
        return null;
    }
}

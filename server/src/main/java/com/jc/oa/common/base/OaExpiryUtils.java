package com.jc.oa.common.base;

import java.time.LocalDate;

/**
 * 材料到期判定 (必填与展示统一 B3 定案 5): 供应商材料、项目挂供应商、结算发起三处同一口径。
 * 纯函数下沉到 common, 让 project 与 supplier 两个域不必互相依赖; 前端 materialRows 同判。
 */
public final class OaExpiryUtils {

    /** NOT NULL 日期列的「未填」哨兵 (founded_on / person_id_expiry) */
    public static final LocalDate EMPTY_DATE = LocalDate.of(1970, 1, 1);

    /** 供应商企业类型「个人」: 无执照恒不拦 */
    private static final int TEAM_TYPE_PERSON = 2;

    private OaExpiryUtils() {
    }

    /**
     * 任一材料源到期日早于今天 = 过期拦; null/哨兵未维护不拦; 剩余 ≤30 天不拦 ——
     * 未维护 ≠ 过期, 判成过期会锁死一批供应商。个人类型无执照恒不拦; 合同源暂空 = 不拦。
     *
     * <p>证件有效期按团队类型取列 (2026-10-30 并轨): 企业 = legal_id_expiry (法人证件,
     * V185 起顶替原 person_id_expiry 的闸位), 个人 = person_id_expiry —— 调用侧两列都传,
     * 本判定按类型二选一, 与前端 materialRows 同口径。</p>
     */
    public static boolean materialExpired(Integer teamType, LocalDate licenseExpiry, LocalDate legalIdExpiry,
            LocalDate personIdExpiry, LocalDate creditReportExpiry, LocalDate contractExpiry) {
        if (Integer.valueOf(TEAM_TYPE_PERSON).equals(teamType)) {
            return expired(personIdExpiry) || expired(creditReportExpiry) || expired(contractExpiry);
        }
        return expired(licenseExpiry) || expired(legalIdExpiry) || expired(creditReportExpiry)
                || expired(contractExpiry);
    }

    private static boolean expired(LocalDate expiry) {
        return expiry != null && !EMPTY_DATE.equals(expiry) && expiry.isBefore(OaTime.today());
    }
}

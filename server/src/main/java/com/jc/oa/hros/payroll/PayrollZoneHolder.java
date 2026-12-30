package com.jc.oa.hros.payroll;

import com.jc.oa.hros.payroll.enums.PayrollZoneEnum;
import java.util.function.Supplier;

/**
 * 薪酬区请求上下文 (ThreadLocal):
 * - NORMAL (zone=0, baseId=null): 本部管理区
 * - CONFIDENTIAL (zone=1, baseId=null): 本部保密区 (/api/payroll-confidential/**)
 * - BASE (zone=2, baseId!=null): 基地经营薪酬 (/api/base-operating/payroll/**, 由服务端校验范围后注入)
 * - CROSS: 自助接口跨三区只读本人数据或考勤跨区反查 (跳过租户区过滤; 身份闸仍由服务层守)
 */
public final class PayrollZoneHolder {

    private static final ThreadLocal<PayrollZoneEnum> ZONE = new ThreadLocal<>();
    private static final ThreadLocal<Long> BASE_ID = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> CROSS = new ThreadLocal<>();

    private PayrollZoneHolder() {
    }

    public static PayrollZoneEnum current() {
        PayrollZoneEnum zone = ZONE.get();
        return zone == null ? PayrollZoneEnum.NORMAL : zone;
    }

    /** 当前请求是否保密区 (/api/payroll-confidential...) */
    public static boolean confidential() {
        return current() == PayrollZoneEnum.CONFIDENTIAL;
    }

    /** 当前请求是否基地薪酬区 (zone=2) */
    public static boolean isBase() {
        return current() == PayrollZoneEnum.BASE;
    }

    /** 当前请求基地 ID (仅 zone=2 返回非空; 其余区恒 null) */
    public static Long currentBaseIdOrNull() {
        return isBase() ? BASE_ID.get() : null;
    }

    /** 当前请求基地 ID (zone=2 必须非空; fail-closed 防串区或落空 base_id) */
    public static long requireBaseId() {
        if (!isBase()) {
            throw new IllegalStateException("PayrollZoneHolder current zone is not BASE");
        }
        Long baseId = BASE_ID.get();
        if (baseId == null || baseId <= 0) {
            throw new IllegalStateException("PayrollZoneHolder BASE zone missing baseId");
        }
        return baseId;
    }

    /** 当前请求是否跨区 (自助 /api/payroll/self/) */
    public static boolean cross() {
        return Boolean.TRUE.equals(CROSS.get());
    }

    public static void set(PayrollZoneEnum zone) {
        if (zone == PayrollZoneEnum.BASE) {
            throw new IllegalArgumentException("BASE zone requires explicit baseId");
        }
        ZONE.set(zone);
        BASE_ID.remove();
        CROSS.remove();
    }

    public static void setBase(long baseId) {
        if (baseId <= 0) {
            throw new IllegalArgumentException("baseId must be positive");
        }
        ZONE.set(PayrollZoneEnum.BASE);
        BASE_ID.set(baseId);
        CROSS.remove();
    }

    public static void setCross() {
        CROSS.set(Boolean.TRUE);
        ZONE.remove();
        BASE_ID.remove();
    }

    public static void clear() {
        ZONE.remove();
        BASE_ID.remove();
        CROSS.remove();
    }

    /** 便于测试/后台调用按管理区或保密区执行 */
    public static <T> T call(PayrollZoneEnum zone, Supplier<T> body) {
        PayrollZoneEnum prevZone = ZONE.get();
        Long prevBaseId = BASE_ID.get();
        Boolean prevCross = CROSS.get();
        set(zone);
        try {
            return body.get();
        } finally {
            restore(prevZone, prevBaseId, prevCross);
        }
    }

    /** 基地薪酬服务端注入上下文 (zone=2, base_id=baseId) */
    public static <T> T callBase(long baseId, Supplier<T> body) {
        PayrollZoneEnum prevZone = ZONE.get();
        Long prevBaseId = BASE_ID.get();
        Boolean prevCross = CROSS.get();
        setBase(baseId);
        try {
            return body.get();
        } finally {
            restore(prevZone, prevBaseId, prevCross);
        }
    }

    public static <T> T callCross(Supplier<T> body) {
        PayrollZoneEnum prevZone = ZONE.get();
        Long prevBaseId = BASE_ID.get();
        Boolean prevCross = CROSS.get();
        setCross();
        try {
            return body.get();
        } finally {
            restore(prevZone, prevBaseId, prevCross);
        }
    }

    private static void restore(PayrollZoneEnum prevZone, Long prevBaseId, Boolean prevCross) {
        clear();
        if (prevZone != null) {
            ZONE.set(prevZone);
        }
        if (prevBaseId != null) {
            BASE_ID.set(prevBaseId);
        }
        if (Boolean.TRUE.equals(prevCross)) {
            CROSS.set(Boolean.TRUE);
        }
    }
}

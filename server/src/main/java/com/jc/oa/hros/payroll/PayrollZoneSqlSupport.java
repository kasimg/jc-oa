package com.jc.oa.hros.payroll;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪酬区查询显式收口 (V333/V463): 13 张 hros_sal_* 表的 Wrapper / 按 id 读写 / 自定义 SQL
 * 一律经本类按当前请求上下文补 (zone, base_id) 条件;
 * - zone=0/1: zone = 0/1 AND base_id IS NULL
 * - zone=2 (BASE): zone = 2 AND base_id = currentBaseId (未注 baseId 抛 IllegalStateException)
 * - CROSS (自助跨区只读本人): 不补 zone/base_id, 由自助服务按本人身份过滤。
 */
@Transactional(propagation = Propagation.MANDATORY)
public final class PayrollZoneSqlSupport {

    private static final String SQL_BASE_ID_EQ = "base_id = {0}";
    private static final String SQL_BASE_ID_IS_NULL = "base_id is null";

    private PayrollZoneSqlSupport() {
    }

    /** 常规/保密区/基地请求需附加的区码; CROSS 跨区返回 null (不限区) */
    public static Integer filterZone() {
        return PayrollZoneHolder.cross() ? null : PayrollZoneHolder.current().code();
    }

    /** 基地薪酬请求需附加的 baseId; 非基地或 CROSS 返回 null */
    public static Long filterBaseId() {
        if (PayrollZoneHolder.cross() || !PayrollZoneHolder.isBase()) {
            return null;
        }
        return PayrollZoneHolder.requireBaseId();
    }

    /** 当前请求是否需按区过滤 (CROSS 不按区过滤) */
    public static boolean scoped() {
        return !PayrollZoneHolder.cross();
    }

    /** Wrapper 查询补 (zone, base_id) 条件 (仅非 CROSS 请求) */
    public static <T> LambdaQueryWrapper<T> query(LambdaQueryWrapper<T> wrapper,
            SFunction<T, ?> zoneColumn) {
        if (scoped()) {
            wrapper.eq(zoneColumn, PayrollZoneHolder.current().code());
            if (PayrollZoneHolder.isBase()) {
                wrapper.apply(SQL_BASE_ID_EQ, PayrollZoneHolder.requireBaseId());
            } else {
                wrapper.apply(SQL_BASE_ID_IS_NULL);
            }
        }
        return wrapper;
    }

    /** Wrapper 更新补 (zone, base_id) 条件 (仅非 CROSS 请求) */
    public static <T> LambdaUpdateWrapper<T> update(LambdaUpdateWrapper<T> wrapper,
            SFunction<T, ?> zoneColumn) {
        if (scoped()) {
            wrapper.eq(zoneColumn, PayrollZoneHolder.current().code());
            if (PayrollZoneHolder.isBase()) {
                wrapper.apply(SQL_BASE_ID_EQ, PayrollZoneHolder.requireBaseId());
            } else {
                wrapper.apply(SQL_BASE_ID_IS_NULL);
            }
        }
        return wrapper;
    }

    /** 按 id 查一行并补当前区条件 (CROSS 不限区; id 空或查无 = null) */
    public static <T> T selectById(BaseMapper<T> mapper, SFunction<T, ?> idColumn,
            SFunction<T, ?> zoneColumn, Serializable id) {
        if (id == null) {
            return null;
        }
        return mapper.selectOne(query(Wrappers.<T>lambdaQuery().eq(idColumn, id), zoneColumn));
    }

    /** 按 id 批量查并补当前区条件 (CROSS 不限区; 空集不发查询) */
    public static <T> List<T> selectByIds(BaseMapper<T> mapper, SFunction<T, ?> idColumn,
            SFunction<T, ?> zoneColumn, Collection<? extends Serializable> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectList(query(Wrappers.<T>lambdaQuery().in(idColumn, ids), zoneColumn));
    }

    /** 按 id 删除并补当前区条件 (CROSS 不限区; id 空不发写) */
    public static <T> int deleteById(BaseMapper<T> mapper, SFunction<T, ?> idColumn,
            SFunction<T, ?> zoneColumn, Serializable id) {
        if (id == null) {
            return 0;
        }
        return mapper.delete(query(Wrappers.<T>lambdaQuery().eq(idColumn, id), zoneColumn));
    }

    /** 按 id 更新并补当前区条件 (CROSS 直接 updateById; 非 CROSS 走 id+zone+base_id 条件更新) */
    public static <T> int updateById(BaseMapper<T> mapper, T entity, SFunction<T, ?> idColumn,
            SFunction<T, ?> zoneColumn) {
        if (!scoped()) {
            return mapper.updateById(entity);
        }
        LambdaUpdateWrapper<T> wrapper = Wrappers.<T>lambdaUpdate().eq(idColumn, idColumn.apply(entity));
        return mapper.update(entity, update(wrapper, zoneColumn));
    }
}

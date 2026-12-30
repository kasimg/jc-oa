package com.jc.oa.common.web;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;

/**
 * 分页入参单源 (收编 12 个 QueryService 逐字复制的私有页参夹取与 11 处分页上限重复定义):
 * 页码下限 1; 每页大小下限 1、上限 {@link OaConstants#PAGE_MAX_SIZE}。
 * 超限一律夹取不放行 (含此前未夹取的 current/limit 直传写法, 属安全语义)。
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 服务端分页照此 —— 入参 {@code of(page,size)} 夹取单源、
 * 出参 {@code PageView}; 别手写 clamp、别自造页壳。</p>
 */
public final class PageSupport {

    private PageSupport() {
    }

    /** 夹取后的分页构造 (selectPage 唯一入口) */
    public static <T> Page<T> of(long page, long size) {
        return new Page<>(clampPage(page), clampSize(size));
    }

    /** 页码下限夹取 (内存分页与空页回显与 of 同口径) */
    public static long clampPage(long page) {
        return Math.max(page, 1);
    }

    /** 每页大小夹取 (同上; 上限 OaConstants.PAGE_MAX_SIZE) */
    public static long clampSize(long size) {
        return Math.min(Math.max(size, 1), OaConstants.PAGE_MAX_SIZE);
    }
}

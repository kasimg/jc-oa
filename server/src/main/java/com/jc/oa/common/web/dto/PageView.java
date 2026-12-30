package com.jc.oa.common.web.dto;

import com.baomidou.mybatisplus.core.metadata.IPage;
import java.util.List;

/**
 * 分页出参形状单源 (total + 页参回显 + rows; 收编 35 个逐字同形的域 PageView record,
 * JSON 字段名 total/page/size/rows 逐字不变, 前端契约不动)。
 *
 * <p>异形分页语义不同各自保留: 审计 {@code OpLogPageView} 是 (total, rows) 双成员壳;
 * {@code ReadGate} 出壳 record 挂 {@code @PolicyKey} 键归属, 与本形状无关。</p>
 *
 * @param total 总条数
 * @param page  当前页码 (回显)
 * @param size  每页大小 (回显)
 * @param rows  当前页行 (entity 或映射后视图)
 */
public record PageView<T>(long total, long page, long size, List<T> rows) {

    /** selectPage 结果直出 (rows = 记录本体) */
    public static <E> PageView<E> of(IPage<E> result) {
        return new PageView<>(result.getTotal(), result.getCurrent(), result.getSize(),
                result.getRecords());
    }

    /** rows 为映射后视图的装配口 (同形装配的单源; rows 由调用方按域 Mapping 现算) */
    public static <E> PageView<E> of(long total, long page, long size, List<E> rows) {
        return new PageView<>(total, page, size, rows);
    }
}

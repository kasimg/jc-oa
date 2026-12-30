package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 职等占用分布视图 (原站 grade/used_list: 通道已用/未用职等 + 分组已用职等;
 * 键名转驼峰, 语义不变 §7.5)。
 */
public record JobGradeUsedView(
        List<Integer> channelUsed,
        List<Integer> channelUnused,
        List<Integer> groupUsed) {
}

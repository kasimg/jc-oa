package com.jc.oa.settle.dto;

import java.util.List;

/** 催办日志聚合行出参 (channels 出数组, 与老 urgeRowOf 逐键一致)。 */
public record SettleUrgeLogView(String pm, String month, String by, String at,
        List<String> channels, String note) {
}

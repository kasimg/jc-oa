package com.jc.oa.sample.service;

/** fixture 正例: 取行 require 单行式 + 条件性取行 (B 类豁免) + if 块内业务动作, 无规则堆积 (期望 0 命中) */
public class SampleWriteService {

    private final SampleQueryService queryService;

    public SampleWriteService(SampleQueryService queryService) {
        this.queryService = queryService;
    }

    public String rename(Long id, String name) {
        SampleEntity row = SampleErrorCode.NOT_FOUND.require(queryService.findOrNull(id));
        if (name == null || name.isBlank()) {
            return row.getName();
        }
        if (row.isLocked()) {
            // 锁定态只记日志放行, 不是规则闸
            return row.getName();
        }
        row.setName(name);
        return row.getName();
    }

    /** B 类: 可选外键非空才取行判空 = 取行单行式的条件性包裹, 红线钦定保留 (存量 7 处形态) */
    public void bindShift(Long id, String shiftRaw) {
        SampleEntity row = SampleErrorCode.NOT_FOUND.require(queryService.findOrNull(id));
        Long shiftId = parseOrNull(shiftRaw);
        if (shiftId != null) {
            SampleErrorCode.SHIFT_NOT_FOUND.require(queryService.shiftById(shiftId));
        }
        row.setShiftId(shiftId);
    }
}

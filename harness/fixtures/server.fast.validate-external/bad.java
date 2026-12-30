package com.jc.oa.sample.service;

/** fixture 反例: if 块内 throw ErrorCode / 裸值 require 自抛 = 校验堆积, 必须外置 *Validator (期望 3 命中) */
public class SampleWriteService {

    private final SampleQueryService queryService;

    public SampleWriteService(SampleQueryService queryService) {
        this.queryService = queryService;
    }

    public void rename(Long id, String name) {
        SampleEntity row = SampleErrorCode.NOT_FOUND.require(queryService.findOrNull(id));
        if (row.isLocked()) {
            throw SampleErrorCode.LOCKED.of();
        }
        if (queryService.existsByName(name)) {
            throw SampleErrorCode.DUPLICATE.of(name);
        }
        row.setName(name);
    }

    /** A 类: 裸值 require 自抛 = 对已有值判空当条件性规则出口, 语义等同 if+throw, 同属须外置类 */
    public void changeChannel(Long id, boolean upgrade) {
        SampleEntity row = SampleErrorCode.NOT_FOUND.require(queryService.findOrNull(id));
        if (upgrade) {
            SampleErrorCode.CHANNEL_REQUIRED.require(row.getChannelId());
        }
    }
}

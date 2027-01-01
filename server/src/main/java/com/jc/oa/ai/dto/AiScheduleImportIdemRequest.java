package com.jc.oa.ai.dto;

/** AI 排班导入幂等请求指纹: 考勤组 + 周期月 + 文件 SHA-256 (同 key 同组同月同文件内容才重放) */
public record AiScheduleImportIdemRequest(
        String groupId,
        String month,
        String fileSha256) {
}

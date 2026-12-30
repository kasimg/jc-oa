package com.jc.oa.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 前端可见业务参数白名单镜像 (2026-11 配置化刀): 绑定与各域 Props 同一批 {@code oa.*} 键,
 * 经 {@code GET /api/config} 以 {@code param.*} 前缀下发给前端 (单源 = application.yml, 前端零重建取新值)。
 *
 * <p>为何在 common 单独声明: system 域读端点不能反向依赖 hros/task/report (域间无环, 红线 A-4b),
 * common 是共享层唯一合法落点。默认值与各域 Props 同值 —— 改默认须两处同步 (域 Props 为准),
 * yml 覆盖值两边绑到的都是同一个键, 天然一致。防作弊/密钥/超时类键<b>永不进本清单</b>
 * (判定线不下发 = 不教作弊者)。</p>
 */
@ConfigurationProperties(prefix = "oa")
public record FrontendProps(
        @DefaultValue Upload upload,
        @DefaultValue Approval approval,
        @DefaultValue Report report,
        @DefaultValue Task task) {

    /** oa.upload.* 白名单 (人事档案单文件 MB; 与 FileProps 同键) */
    public record Upload(
            @DefaultValue("10")
            int personnelMaxFileMb) {
    }

    /** oa.approval.* 白名单 (附件数/链长; 与 ApprovalProps 同键) */
    public record Approval(
            @DefaultValue("10")
            int attachMaxFiles,
            @DefaultValue("10")
            int chainMaxSize) {
    }

    /** oa.report.* 白名单 (汇报对象/附件上限; 与 ReportProps 同键) */
    public record Report(
            @DefaultValue("50")
            int maxReceivers,
            @DefaultValue("10")
            int maxAttachments) {
    }

    /** oa.task.* 白名单 (单次下发人数; 与 TaskProps 同键) */
    public record Task(
            @DefaultValue("200")
            int maxAssignees) {
    }
}

package com.jc.oa.ar.dto;

/**
 * 记录催收请求 (契约 §2 /dunning): id* way* note*。way 值域 电话/邮件/企业微信/上门。
 */
public record ArDunningRequest(String id, String way, String note) {
}

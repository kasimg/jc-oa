package com.jc.oa.project.dto;

/** 项目留痕单条出参 ({at,act,who,detail}, 正序; 价格类 action 分流进 pricingLogs 不重复出现)。 */
public record ProjectLogView(String at, String act, String who, String detail) {
}

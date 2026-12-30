package com.jc.oa.project.dto;

/** 价格留痕单条出参 ({at,act,who,target,from,to}; from/to = old/new_value)。 */
public record ProjectPricingLogView(String at, String act, String who, String target,
        String from, String to) {
}

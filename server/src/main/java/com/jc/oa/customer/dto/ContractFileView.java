package com.jc.oa.customer.dto;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 合同附件行 (contracts.files[] 元素, PR4 补刀: 随 ContractView 一起具名化)。
 * 两代形状并集: V31 {@code {id,name,size,type}} 与本仓前端 {@code {name,size,url}}。
 * size 是字节数 (number, 前端 fmtSize 吃 number 不吃 string), 非 Integer 莫选 ——
 * Long 会被全局约定转成字符串。
 *
 * <p>不带 @JsonFilter/@Masked: 无金额键, fieldAcl[contracts].hide 不含本类字段;
 * 若将来 files 里出现金额键, 必须连带挂三件套 (与 ContractTermView 同款), 否则 HIDE 静默失效。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContractFileView(
        String id,
        String name,
        Integer size,
        String type,
        String url) {

    /** 反序列化后折默认: String 组件 null → "" */
    public ContractFileView compact() {
        return new ContractFileView(
                id == null ? EMPTY : id, name == null ? EMPTY : name, size,
                type == null ? EMPTY : type, url == null ? EMPTY : url);
    }
}

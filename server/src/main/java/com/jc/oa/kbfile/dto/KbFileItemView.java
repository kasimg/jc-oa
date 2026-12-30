package com.jc.oa.kbfile.dto;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 公司资料附件行 (kb_file.files[] 元素, V64 JSONB 载体 {@code [{path,name,size,type}]})。
 * size 是字节数 (number, 前端 fmtSize 吃 number 不吃 string), 非 Integer 莫选 ——
 * Long 会被全局约定转成字符串 (照 ContractFileView 先例)。
 *
 * <p>不带 @JsonFilter/@Masked: 无敏感键, fieldAcl[kbfiles] 零登记 (照 ContractFileView 先例);
 * 若将来 files 里出现敏感键, 必须连带挂三件套, 否则 HIDE 静默失效。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record KbFileItemView(
        String path,
        String name,
        Integer size,
        String type) {

    /** 反序列化后折默认: String 组件 null → "" */
    public KbFileItemView compact() {
        return new KbFileItemView(path == null ? EMPTY : path, name == null ? EMPTY : name,
                size, type == null ? EMPTY : type);
    }
}

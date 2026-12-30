package com.jc.oa.settle.dto;

/** 结算单材料条目出参 ({id,name,size,type,path,at,by}, size JSON number 保真走 Object)。 */
public record SettleFileItemView(String id, String name, Object size, String type, String path,
        String at, String by) {
}

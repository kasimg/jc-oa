package com.jc.oa.common.file;

/** 附件上传出参 ({name,size,type,path}, path 空串 = 无实体件口径的前端 ArFile 同族)。 */
public record FileUploadView(String name, Object size, String type, String path) {
}

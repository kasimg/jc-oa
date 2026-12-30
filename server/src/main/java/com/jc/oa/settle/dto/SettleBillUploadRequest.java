package com.jc.oa.settle.dto;

/** 供应商上传材料并确认 (契约 §2 /bill-upload, billUpload): id* who? files[]?。 */
public record SettleBillUploadRequest(String id, String who, SettleBillFilesRequest files) {
}

package com.jc.oa.ar.dto;

import java.util.List;

/**
 * 上传客户结算单请求 (契约 §2 /upload-settle): id* files[]{name,size}。空 files → AR-0005。
 */
public record ArUploadSettleRequest(String id, List<ArSettleFileRequest> files) {
}

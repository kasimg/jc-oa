package com.jc.oa.ar.dto;

import java.math.BigDecimal;

/**
 * 客户结算单附件输入 (契约 §2 /upload-settle files[]{name,size}; 契约 §5-C3 红冲同源
 * 附件形状 {id,name,size,at} 的 id/at 由服务端生成, 前端只传 name/size)。
 * path = 附件落盘相对路径 (E5); 缺省空串 = 只有元数据无实体件。
 */
public record ArSettleFileRequest(String name, BigDecimal size, String path) {
}

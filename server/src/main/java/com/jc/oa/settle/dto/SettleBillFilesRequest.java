package com.jc.oa.settle.dto;

import java.util.List;

/** 结算单材料包 (契约 §2 /bill-upload files[]): 盖章件+发票各至少 1 份 (STL-0006);
 */
public record SettleBillFilesRequest(List<SettleBillFileRequest> stamps, List<SettleBillFileRequest> invs) {
}

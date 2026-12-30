package com.jc.oa.common.trail.dto;

import com.jc.oa.common.trail.enums.TrailVisibilityEnum;

import java.util.ArrayList;
import java.util.List;

/**
 * 留痕单据身份 (各业务域扩展钩子公共入参): 单据及版本、项目与供应商快照、供应商可见标注。
 * projectCodes 供多项目单据 (如跨项目结算单) 被项目数据范围并集裁行; 缺省由 projectCode 派生。
 */
public record TrailDocumentInput(String docType, Long docId, String docCode, Integer docVersion,
        String projectCode, String projectName, List<String> projectCodes,
        String supplierCode, String supplierName, String visibility) {

    /** 常用构造: 单项目、内部可见 (供应商可见用 {@link #supplierVisible()}) */
    public TrailDocumentInput(String docType, Long docId, String docCode, Integer docVersion,
            String projectCode, String projectName, String supplierCode, String supplierName) {
        this(docType, docId, docCode, docVersion, projectCode, projectName, List.of(),
                supplierCode, supplierName, TrailVisibilityEnum.INTERNAL.code());
    }

    public TrailDocumentInput withProjectCodes(List<String> codes) {
        return new TrailDocumentInput(docType, docId, docCode, docVersion, projectCode, projectName,
                codes == null ? List.of() : new ArrayList<>(codes), supplierCode, supplierName, visibility);
    }

    public TrailDocumentInput supplierVisible() {
        return new TrailDocumentInput(docType, docId, docCode, docVersion, projectCode, projectName,
                projectCodes, supplierCode, supplierName, TrailVisibilityEnum.SUPPLIER.code());
    }
}

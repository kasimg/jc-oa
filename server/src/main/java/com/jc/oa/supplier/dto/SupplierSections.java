package com.jc.oa.supplier.dto;

import java.util.List;

/** 行聚合尾部段 (27 标量之后的组件原序, checkstyle 方法 40 行上限的拆分载体; V61 起法人身份证正/反两段)。 */
public record SupplierSections(List<Object> tags, List<SupplierContactView> contacts,
        List<SupplierAccountView> accounts, List<SupplierFileView> bases,
        List<SupplierFileView> licenseFiles, List<SupplierFileView> legalIdFrontFiles,
        List<SupplierFileView> legalIdBackFiles, List<SupplierFileView> creditFiles,
        List<SupplierFileView> taxFiles, List<SupplierFileView> otherFiles,
        List<SupplierExpView> exp,
        List<SupplierChangeReqView> changeReqs, List<SupplierLogView> logs,
        String createdAt, List<SupplierAgreementView> agreements) {
}

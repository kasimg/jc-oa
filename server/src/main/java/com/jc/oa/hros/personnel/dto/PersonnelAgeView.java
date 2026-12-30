package com.jc.oa.hros.personnel.dto;

/**
 * 员工工龄/司龄视图 (详情「基本信息」卡 + 编辑主档弹窗共用)。
 * workAge/serviceAge = 有效展示值 (手改优先); workAgeAuto/serviceAgeAuto = 自动推算值
 * (编辑弹窗「恢复自动」用); workAgeManual/serviceAgeManual = 是否手改冻结。
 */
public record PersonnelAgeView(
        String workAge,
        String serviceAge,
        String workAgeAuto,
        String serviceAgeAuto,
        boolean workAgeManual,
        boolean serviceAgeManual) {
}
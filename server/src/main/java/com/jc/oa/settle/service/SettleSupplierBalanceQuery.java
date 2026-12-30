package com.jc.oa.settle.service;

import java.util.Set;

/** 供应商余额筛选入参; allowedProjects = 调用方预裁的可见/筛选项目编号集 (null = 不额外限制; 票 06 经营分析) */
public record SettleSupplierBalanceQuery(String from, String to, String month, String supplier,
        String payer, String project, String customer, Set<String> allowedProjects) {
    public SettleSupplierBalanceQuery(String from, String to, String month, String supplier,
            String payer, String project, String customer) {
        this(from, to, month, supplier, payer, project, customer, null);
    }
}

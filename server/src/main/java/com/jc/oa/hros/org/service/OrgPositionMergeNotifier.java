package com.jc.oa.hros.org.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 岗位合并事实分发器: 组织域只声明「源岗位 → 目标岗位」这件事, 不直接改 hros_employee。
 * 与部门合并同款跨域口径 (红线 D19b/19e): 员工表归人事域写, 承接域实现 {@link OrgFactHandler}
 * 登记 (Spring 收集全部 handler bean), 合并事务内同事务直调, 承接失败合并整体回滚。
 * (2026-11-06 事件统一刀: 原 Spring 广播形态收敛为分发器直调, 语义等价。)
 */
@Component
@RequiredArgsConstructor
public class OrgPositionMergeNotifier {

    private final List<OrgFactHandler> handlers;

    /** 合并事实 (嵌套 record 豁免 dto 包约束; 承接方按源/目标岗位 id 定位员工) */
    public record JobTitleMerged(Long srcId, Long destId) {
    }

    /** 合并校验通过后分发 (调用方保证处于事务内); 同事务直调, 承接失败整体回滚 */
    public void publish(Long srcId, Long destId) {
        JobTitleMerged fact = new JobTitleMerged(srcId, destId);
        handlers.forEach(h -> h.onJobTitleMerged(fact));
    }
}

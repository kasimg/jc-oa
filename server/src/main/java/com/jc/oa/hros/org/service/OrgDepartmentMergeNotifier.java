package com.jc.oa.hros.org.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 部门合并事实分发器: 组织域只声明「源→目标」这件事, 不直接改 hros_employee。
 * 为什么走分发器: 人事域已依赖组织域 (员工挂部门), 组织域反向注入人事写服务会形成
 * 包间双向依赖; 由承接域实现 {@link OrgFactHandler} 登记 (Spring 收集全部 handler bean),
 * 在合并事务内同事务直调完成员工改挂, 承接失败合并整体回滚 —— 跨域写不越过「谁的表谁写」。
 * (2026-11-06 事件统一刀: 原 Spring 广播形态收敛为分发器直调, 语义等价。)
 */
@Component
@RequiredArgsConstructor
public class OrgDepartmentMergeNotifier {

    private final List<OrgFactHandler> handlers;

    /** 合并事实 (嵌套 record 豁免 dto 包约束; 承接方按源/目标部门 id 自行定位在职员工) */
    public record DepartmentMerged(Long srcId, Long destId) {
    }

    /** 合并校验通过后分发; 同事务直调, 承接失败合并整体回滚 */
    public void publish(Long srcId, Long destId) {
        DepartmentMerged fact = new DepartmentMerged(srcId, destId);
        handlers.forEach(h -> h.onDepartmentMerged(fact));
    }
}

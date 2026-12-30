package com.jc.oa.project.service;

/**
 * 换客户解除原客户合同与本项目关联的承接端口 (归属域 customer 的 ContractProjectUnlinkWriteService 实现):
 * 项目域只声明事实, 同事务直调承接方, 失败整体回滚; 依赖方向 = 承接域 -> 项目域.
 * 保留裁决 (单实现接口): 跨域窄写窗口约定由归属域实现端口, 避免项目域反向依赖客户域 bean/facade 登记.
 */
public interface ProjectContractUnlinkHandler {

    /** 解除原客户合同与本项目关联; 返回解除数量 */
    int unlinkProject(long customerId, String projectCode);
}

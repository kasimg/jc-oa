package com.jc.oa.asset.dto;

import java.math.BigDecimal;

/**
 * POST /api/asset/save 请求体 (新增/编辑合一, id 空 = 新增) —— 前端建档抽屉/维护抽屉。
 *
 * <p>键名对齐本仓前端 {@code src/data/assets.ts} 的 AssetForm 逐键; id 是资产编号本体
 * (一物一码), 编辑分支不收 code 修改。buyOn/leaseTo/useTo 是 'YYYY-MM-DD' 日期串。
 * at/by 属库侧事实, 本 DTO 不收 —— 操作人取会话。校验在 service (DTO 不挂 Bean Validation
 * 免 COMMON-0001 抢文案, CoAcct 先例)。
 * 折旧四参 (depreciate/useMonths/residualRate/depFrom) 随 AS2 下线删除 (V42 删列);
 * 审核三键 (audited/auditAt/auditBy) 随 AS5 入库审核下线删除 (V43 删列);
 * warrantyTo 随 AS6 停止读写删除 (「保修至」不借壳给「到期时间」, warranty_to 列保留),
 * lease/leaseTo/useTo 三键顶上 (oa-src 2792ce9: 界面一个日期框, 库里按是否租赁分两键);
 * AB4 加 consumable 是否易耗品 (null 按 FALSE 归一, 存量按否不回填)。</p>
 *
 * @param id 资产编号; 空 = 新增
 * @param code 资产编号 (编号人工化: 新增必填非空 trim ≤32, 重复拒; 编辑分支忽略 ——
 *             编号建档后锁定不可改, 错了删了重录)
 * @param name 名称
 * @param org 使用部门 (V325 引 hros_department.id 文本/精确部门名双认; 字典 assetOrg 退役)
 * @param cat 类别编码或中文名
 * @param model 型号
 * @param sn 序列号 SN
 * @param buyOn 购入日期 YYYY-MM-DD
 * @param price 价格 (不含税)
 * @param lease 是否租赁: true=租赁, false/null=购买 (存量不回填)
 * @param consumable 是否易耗品: true=易耗品, false/null=固定资产 (null 按 FALSE 归一, AB4)
 * @param leaseTo 租赁到期时间 YYYY-MM-DD (lease=true 时界面日期框落此键)
 * @param useTo 使用到期时间 YYYY-MM-DD (lease=false/null 时界面日期框落此键)
 * @param place 存放地
 * @param dept 使用区域 (原「使用部门」, 2026-11-02 只改词面; 空 = 不限)
 * @param project 使用项目 (prj_project.code; 空 = 公共设备)
 * @param note 备注
 * @param isPublic 是否公共 (V330 纯性质标记: 空调/会议室电视等公用设施, 与权限无关; null 按 FALSE 归一)
 */
public record AssetSaveRequest(String id, String code, String name, String org, String cat, String model,
        String sn, String buyOn, BigDecimal price, Boolean lease, Boolean consumable, String leaseTo,
        String useTo, String place, String dept, String project, String note, Boolean isPublic) {
}

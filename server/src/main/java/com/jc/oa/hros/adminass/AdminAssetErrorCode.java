package com.jc.oa.hros.adminass;

import com.jc.oa.common.web.ErrorCode;

/**
 * 行政管理域错误码 (ADM-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 CON/SOC-1xxx 先例)。
 * 〔台账桩定位自研定案〕: 只落「列表 + 登记/编辑 + 报废/领用/归还」最小闭环 ——
 * 采购入库、盘点、维修工单、与审批流联动全部不做 (区别于一期 jc-oa asset 流程化固资,
 * 本域是无流程纯登记簿); 状态列不经 save 写入, 只经三个动作口流转 (同招聘候选人「建档不碰状态」口径)。
 */
public enum AdminAssetErrorCode implements ErrorCode {

    /** 资产不存在 (含逻辑删 / id 非数字) */
    ASSET_NOT_FOUND("ADM-1001", "资产记录不存在或已删除"),

    /** 资产编号未删行内唯一 (编辑排除自身; DB partial unique 兜底) */
    ASSET_NO_DUPLICATE("ADM-1002", "资产编号「{}」已存在"),

    /** 类别码非 1 办公设备 / 2 办公用品 / 3 印章证照 */
    CATEGORY_INVALID("ADM-1003", "资产类别 {} 不是合法码值（1 办公设备/2 办公用品/3 印章证照）"),

    /** 员工不存在 (含逻辑删; hros_employee 只读反查) */
    EMPLOYEE_NOT_FOUND("ADM-1004", "员工 {} 不存在或已删除"),

    /** 非法状态流转 (领用须闲置 / 归还与报废物须未报废, 出当前态词面) */
    STATUS_TRANSITION_INVALID("ADM-1005", "该操作要求的前置状态不满足（当前状态：{}）"),

    /** 报废终态拒改 (编辑/领用/归还/重复报废同走本码; 〔台账桩裁剪〕无报废回退动作) */
    SCRAPPED_FROZEN("ADM-1006", "资产已报废，终态不可再编辑或流转"),

    /** 领用必须指定员工 */
    HOLDER_REQUIRED("ADM-1007", "领用必须指定领用员工"),

    /** 写侧 id 必须为数字串 (读侧筛选才允许非法值折未筛选) */
    ID_INVALID("ADM-1008", "id {} 不是合法数字");

    private final String code;
    private final String message;

    AdminAssetErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}

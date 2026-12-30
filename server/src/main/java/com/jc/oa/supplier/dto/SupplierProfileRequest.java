package com.jc.oa.supplier.dto;

import java.util.List;

/**
 * 供应商资料快照 (契约 §2 /save 与 /change-submit 同形, 平铺): 13 基础标量 + 14 资质标量
 * (含 idNo 法人证件号码 (原「负责人证件号码」, 2026-10-30 并轨冠「法人」) —— 个人类型的唯一去重键, 企业档缺省时按法人证件号镜像)
 * + contacts[] + accounts[]; files 六组仅 /change-submit 携带 (门户初始填报含材料,
 * admin /save 不传 → 忽略)。所有标量可选 —— 「清空」走空串, 服务端统一归一落库。
 *
 * @param id 档案编号 S-00xx (/save 与 /change-submit 必填)
 */
public record SupplierProfileRequest(
        String id,
        String name,
        String type,
        String cat,
        Boolean overseas,
        String legal,
        String regAddr,
        String addrDetail,
        Object capital,
        String foundedAt,
        String firstCoop,
        Object lastRevenue,
        String revShare,
        Integer people,
        String usci,
        String licenseExp,
        Boolean special,
        String taxRate,
        Boolean agreement,
        String credit,
        String agreementNo,
        String agreementSignedOn,
        String legalIdNo,
        String legalIdExp,
        String idType,
        String idNo,
        String idExp,
        String creditExp,
        List<Contact> contacts,
        List<Account> accounts,
        List<FileItem> bases,
        List<FileItem> licenseFiles,
        List<FileItem> legalIdFrontFiles,
        List<FileItem> legalIdBackFiles,
        List<FileItem> creditFiles,
        List<FileItem> taxFiles,
        List<FileItem> otherFiles,
        /** 存量在途变更单 payload 的历史键 (V61 前 legalId 组): 仅保位让反序列化不炸, confirm 时归正面 */
        List<FileItem> legalIdFiles,
        List<Agreement> agreements) {

    /** 联系人行 (role: 主对接人/备用对接人/普通; main 与 role 冗余, 后端以 role 归一) */
    public record Contact(String name, String title, String phone, String email,
            String wechat, String role, Boolean main) {
    }

    /** 收款账户行 (id = 稳定库主键, 新增可空; def = 默认账户; remark = 选填备注/用途) */
    public record Account(Long id, String bank, String bankNo, String acct, String holder,
            Boolean def, String remark) {
    }

    /** 框架协议行。清单整体提交，新增不带 id。 */
    public record Agreement(Long id, String agreementNo, String signedOn, String remark, Boolean def) {
    }

    /** 材料文件行 (size 为 KB; path = /file/upload 落盘相对路径, 真上传; 空 = 历史行无实体件) */
    public record FileItem(String name, Object size, String path) {
    }
}

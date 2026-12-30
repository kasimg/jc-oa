package com.jc.oa.reim.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 账号跨域只读反查 (sys_user; 禁写)。两条投影方向不同、不许混用 (2026-11-06 数据域清欠期②
 * 报销纯投影收编, 自 ReimLogMapper 迁出):
 * accounts 是 nickname→username，供行级 account 键（=「申请人」的登录名，契约 §1 既有口径，
 * 先例 SupplierAccountRefMapper.nicknames）; accountIndex 是 id→username，供 logs[].acct
 * （=「点这一格按钮的那个会话」，读的是留痕行自己的 created_by，先例 SettleRefMapper.accountIndex）。
 * 都不判启用: 已停用的账号当年照样批过单，把人和停用状态一起抹掉就不是留痕了。
 */
@Mapper
public interface ReimUserRefMapper {

    /** 昵称→登录名行 (accounts) */
    record NickRef(String nick, String uname) {
    }

    /** 账号投影行 (accountIndex) */
    record AcctRef(Long uid, String u) {
    }

    @Select("select nickname as nick, username as uname from sys_user where deleted = false")
    List<NickRef> accounts();

    @Select("select id as uid, username as u from sys_user where deleted = false")
    List<AcctRef> accountIndex();
}

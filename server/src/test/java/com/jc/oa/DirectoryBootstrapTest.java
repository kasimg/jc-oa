package com.jc.oa;

import com.jc.oa.common.bootstrap.DirectorySource;
import com.jc.oa.common.web.DirectoryController;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * directory 目录契约 (批次 0.5/D1 立, B9b 聚合退役翻面 = 独立读端点 GET /api/directory):
 * ① 端点裸数组直出 (B1a: 不吃 ReadGate 壳, 全员同形下发定案);
 * ② 只发启用内部账号 (停用/供应商账号不进目录);
 * ③ 行形状 username/displayName/role/roleName, 角色与账号列表同源。
 *
 * <p>沙箱口径 (2026-10-22 存量债刀): 测试库 Flyway-only, 而 V105 复刻审批种子 (seed_apr01..03,
 * V106 修登录形态) 已先往 sys_user 播号 —— {@code AdminBootstrapRunner}「空表才造 admin」的前提
 * (jc-oa 时代「既有账号 = 引导的 admin」) 在沙箱新库恒不成立, admin 账号根本不会被引导出来。
 * 本类不再依赖引导链供号, 改测试内夹具按 Runner 同款形状 (内部/启用/挂 V4 admin 角色) 自备 admin。</p>
 */
public class DirectoryBootstrapTest extends OaIntegrationTest {

    @Autowired
    DirectoryController directoryController;

    @Autowired
    DirectorySource directory;

    @Autowired
    SysUserMapper userMapper;

    /** 自备 admin (Runner 同形: 内部启用 + V4 admin 角色绑定; 幂等, 已有则复用) */
    @BeforeEach
    void ensureAdminAccount() {
        Long existing = jdbc.queryForObject(
                "select count(*) from sys_user where username = ? and not deleted",
                Long.class, SystemConstants.ADMIN);
        if (existing > 0) {
            return;
        }
        SysUserEntity admin = new SysUserEntity();
        admin.setUsername(SystemConstants.ADMIN);
        admin.setNickname(SystemConstants.ADMIN_NICKNAME);
        admin.setUserType(0);
        admin.setStatus(0);
        admin.setPassword("dir-fixture-placeholder");
        admin.setMustChangePassword(false);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(admin);
        jdbc.update("insert into sys_user_role (user_id, role_id) "
                        + "select u.id, r.id from sys_user u, sys_role r "
                        + "where u.username = ? and r.role_key = 'admin' "
                        + "on conflict (user_id, role_id) do nothing",
                SystemConstants.ADMIN);
    }

    @Test
    void directoryEndpointServesTheSameRows() {
        // 端点直调 (原顶层键格换代): 裸数组行与 DirectorySource 本体同源同序
        List<DirectorySource.Row> served = directoryController.directory().data();
        assertThat(served).isEqualTo(directory.rows()).isNotEmpty();
    }

    @Test
    void adminIsListedWithRoleKeyAndName() {
        DirectorySource.Row admin = directory.rows().stream()
                .filter(r -> "admin".equals(r.username())).findFirst().orElseThrow();
        assertThat(admin.role()).isEqualTo("admin");
        assertThat(admin.roleName()).isEqualTo("管理员");
        assertThat(admin.displayName()).isNotBlank();
    }

    @Test
    void disabledInternalAndSupplierAccountsAreExcluded() {
        insertAccount("dir_disabled", 0, 1, null);
        insertAccount("dir_supplier", 1, 0, null);
        List<String> usernames = directory.rows().stream().map(DirectorySource.Row::username).toList();
        assertThat(usernames).doesNotContain("dir_disabled", "dir_supplier").contains("admin");
    }

    @Test
    void demoSeedAccountsAreExcluded() {
        // 2026-11-13 生产修复: V105 演示种子 (Flyway 自带 seed_apr01..03, 启用内部 + remark
        // 「演示: 」前缀) 不进用户可见通讯录
        List<String> usernames = directory.rows().stream().map(DirectorySource.Row::username).toList();
        assertThat(usernames).doesNotContain("seed_apr01", "seed_apr02", "seed_apr03");
        // 前缀不匹配的普通备注不误伤 (只有「演示: 」整前缀才排除)
        insertAccount("dir_demo_probe", 0, 0, "演示样例之外: 普通备注");
        insertAccount("dir_demo_seed", 0, 0, "演示: 审批域用户 (不可登录)");
        List<String> after = directory.rows().stream().map(DirectorySource.Row::username).toList();
        assertThat(after).contains("dir_demo_probe").doesNotContain("dir_demo_seed");
    }

    /** 直插隔离账号 (审计字段无关断言, 填充器会补 created_by 等; remark 传 null = 普通账号) */
    private void insertAccount(String username, int userType, int status, String remark) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname(username);
        user.setUserType(userType);
        user.setStatus(status);
        user.setRemark(remark);
        user.setPassword("x");
        user.setMustChangePassword(false);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
    }
}

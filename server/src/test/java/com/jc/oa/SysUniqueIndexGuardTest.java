package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.system.auth.SysManageErrorCode;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserEntity;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 校验矩阵刀①: sys_role.name / sys_user.username 的 partial 唯一索引兜底语义
 * (迁移 V262 / V1)。应用层查重是主闸, 索引只在两层之间兜——本类钉三件事:
 *
 * <p>① 并发窗口绕过服务层查重直插同名活行 → 撞 uk 由 DupKeyGuard 折人话码 (不冒 SYS-500);
 * ② partial 判定面 = 只看未删行: 逻辑删行不占名, 删后可复用 (与 @TableLogic 查重同判据);
 * ③ 存量脏数据会让应用层静默放过 (selectCount 不看自己刚插的行之外的并发), 索引拦下。</p>
 */
@Tag("release-boundary")
public class SysUniqueIndexGuardTest extends SysadminTestSupport {

    @Test
    void duplicateRoleNameRejectedByIndex() {
        // 绕开 service 查重直插两行同名 —— 模拟并发窗口里两次 create 都通过了 requireNameFree
        insertRole("qa_uk_dup_a", "QA 索引重名");
        assertThatThrownBy(() -> insertRole("qa_uk_dup_b", "QA 索引重名"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_sys_role_name");
    }

    @Test
    void duplicateUsernameRejectedByIndex() {
        insertUser("qa.uk.dup.a", "QA 索引重号甲");
        assertThatThrownBy(() -> insertUser("qa.uk.dup.a", "QA 索引重号乙"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_sys_user_username");
    }

    /** 删行不占名: 逻辑删后同名可直插 (partial 索引判据 = 未删行, 与 @TableLogic 一致) */
    @Test
    void softDeletedRoleFreesName() {
        Long id = insertRole("qa_uk_free_a", "QA 复用名");
        sysRoleMapper.deleteById(id);
        insertRole("qa_uk_free_b", "QA 复用名");
    }

    /** 账号同理 (账号本身无删除入口, 此处直造逻辑删行验索引语义) */
    @Test
    void softDeletedUserFreesUsername() {
        Long id = insertUser("qa.uk.free", "QA 复用号");
        sysUserMapper.deleteById(id);
        insertUser("qa.uk.free", "QA 复用号二");
    }

    /** 并发窗口撞索引时的翻译面: uk_sys_role_name → SYS-0011, 不落 SYS-500 */
    @Test
    void dupKeyGuardMapsRoleNameConstraint() {
        BizException e = assertThatThrownBy(() -> DupKeyGuard.guard(() -> {
            throw new DuplicateKeyException(
                    "duplicate key value violates unique constraint \"uk_sys_role_name\"");
        }, SysManageErrorCode.DUP_UKS)).asInstanceOf(
                InstanceOfAssertFactories.type(BizException.class)).actual();
        assertThat(e.getErrorCode().code()).isEqualTo("SYS-0011");
    }

    /** 同一时刻两线程插同名 → 恰一个成功, 另一个撞索引 (真并发窗口, 不是顺序插) */
    @Test
    void concurrentRoleInsertLetsExactlyOneThrough() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        try {
            Future<Boolean> a = pool.submit(racers("qa_conc_a", "QA 并发重名", gate));
            Future<Boolean> b = pool.submit(racers("qa_conc_b", "QA 并发重名", gate));
            gate.countDown();
            assertThat(a.get(20, TimeUnit.SECONDS) ^ b.get(20, TimeUnit.SECONDS))
                    .as("并发同名插入须恰一成一败").isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Boolean> racers(String code, String name, CountDownLatch gate) {
        return () -> {
            gate.await(10, TimeUnit.SECONDS);
            try {
                insertRole(code, name);
                return true;
            } catch (DuplicateKeyException e) {
                return false;
            }
        };
    }

    private Long insertRole(String code, String name) {
        SysRoleEntity role = new SysRoleEntity();
        role.setRoleKey(code);
        role.setName(name);
        role.setParentId(roleIdOf("employee"));
        role.setDataScope(5);
        role.setIsPreset(false);
        role.setStatus(0);
        role.setOrderNum(999);
        sysRoleMapper.insert(role);
        return role.getId();
    }

    private Long insertUser(String username, String nickname) {
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname(nickname);
        user.setPassword(encoder.encode(PW));
        user.setUserType(0);
        user.setStatus(0);
        user.setPwdWrongCount(0);
        user.setMustChangePassword(false);
        sysUserMapper.insert(user);
        return user.getId();
    }

    private Long roleIdOf(String roleKey) {
        SysRoleEntity role = sysRoleMapper.selectOne(Wrappers.<SysRoleEntity>lambdaQuery()
                .eq(SysRoleEntity::getRoleKey, roleKey));
        return role == null ? null : role.getId();
    }
}

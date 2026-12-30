package com.jc.oa.permission;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * policy 新鲜度钉 (设计稿 §3.2「新鲜度钉」): 重跑生成器与磁盘上的 policy 逐字节比对, 漂移即红。
 *
 * <p>改权限的正确姿势是改注解 → 重跑生成器 → 金矩阵逐格报出变了哪几格 → 评审 diff 提交;
 * 这条测试砍掉的是「改了 contributor 忘了改 policy」和「手改 JSON 图省事」两条捷径。
 * 先例: 前端仓 OPT-03 的 tests/map.test.ts 同一纪律。</p>
 */
class PermissionPolicyFreshTest {

    @Test
    @DisplayName("磁盘上的 permission-policy.json 必须与代码同源 (--check 退出码 0)")
    void policyOnDiskMatchesCode() throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process process = new ProcessBuilder(java.toString(), "tools/GenPermissionPolicy.java", "--check")
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor(5, TimeUnit.MINUTES)).as("生成器超时").isTrue();
        assertThat(process.exitValue())
                .as("--check 输出:\n" + output)
                .isZero();
    }
}

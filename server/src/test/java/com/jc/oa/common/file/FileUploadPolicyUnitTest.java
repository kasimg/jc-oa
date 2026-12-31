package com.jc.oa.common.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.jc.oa.common.config.OaProps;
import com.jc.oa.common.web.BizException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 9 域上传后缀管控策略单测 (ADR 0023): 黑名单全覆盖、可配置扩展白名单、黑名单优先级高于白名单。
 */
class FileUploadPolicyUnitTest {

    private static final byte[] SAMPLE = "hello".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tempDir;

    @Test
    void allDangerousExtensionsAreRejectedEvenWhenConfiguredInExtraAllowedExts() {
        List<String> extraWithDangerous = List.of(" .STEP ", "HTML", "svg", ".js", "exe", "sh");
        FileStore store = newStore(extraWithDangerous);
        SecurityContextHolder.clearContext();

        // 自定义合法后缀放行 (归一化: 去空格、去前导点、转小写)
        FileStore.Stored stored = store.store("settle", file("model.step"));
        assertThat(stored.path()).matches("settle/\\d{6}/[0-9a-f]{12}_model\\.step");

        // 全部 26 个高危可执行/脚本后缀恒拒 (即便在 extraAllowedExts 中配置也必须被黑名单拦下)
        for (String badExt : FileConstants.DENIED_UPLOAD_EXTS) {
            assertThatThrownBy(() -> store.store("settle", file("evil." + badExt)))
                    .isInstanceOf(BizException.class)
                    .extracting(ex -> ((BizException) ex).getErrorCode().code())
                    .isEqualTo("FILE-0006");
        }
    }

    @Test
    void noPrincipalSkipsOwnerPersistence() {
        FileUploadOwnerWriter ownerWriter = mock(FileUploadOwnerWriter.class);
        OaProps oaProps = mock(OaProps.class);
        org.mockito.Mockito.when(oaProps.uploadDir()).thenReturn(tempDir.toString());
        FileStore store = new FileStore(oaProps, new FileProps(10, 10, List.of()), ownerWriter);
        SecurityContextHolder.clearContext();

        store.store("contract", file("doc.pdf"));
        verifyNoInteractions(ownerWriter);
    }

    @Test
    void orphanFileIsDeletedWhenOwnerWriterThrows() throws Exception {
        FileUploadOwnerWriter ownerWriter = mock(FileUploadOwnerWriter.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("db down"))
                .when(ownerWriter).record(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyLong());
        OaProps oaProps = mock(OaProps.class);
        org.mockito.Mockito.when(oaProps.uploadDir()).thenReturn(tempDir.toString());
        FileStore store = new FileStore(oaProps, new FileProps(10, 10, List.of()), ownerWriter);

        com.jc.oa.common.security.LoginPrincipal principal =
                new com.jc.oa.common.security.LoginPrincipal(42L, "alice", "Alice", false);
        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        principal, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            assertThatThrownBy(() -> store.store("contract", file("doc.pdf")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("db down");
            try (var stream = java.nio.file.Files.walk(tempDir)) {
                long regularFiles = stream.filter(java.nio.file.Files::isRegularFile).count();
                assertThat(regularFiles).isZero();
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private FileStore newStore(List<String> extraAllowedExts) {
        OaProps oaProps = mock(OaProps.class);
        org.mockito.Mockito.when(oaProps.uploadDir()).thenReturn(tempDir.toString());
        return new FileStore(oaProps, new FileProps(10, 10, extraAllowedExts), mock(FileUploadOwnerWriter.class));
    }

    private static MockMultipartFile file(String name) {
        return new MockMultipartFile("file", name, "application/octet-stream", SAMPLE);
    }
}

package com.jc.oa.kbfile.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.file.FileBizZipSource;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.KbFileErrorCode;
import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.entity.KbFileEntity;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import com.jc.oa.kbfile.mapping.KbFileMapping;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 公司资料打包下载 (任务计划 2026-12-15, 2026-12-16 测后改单「多附件一包」, 同日三改流式):
 * 实现 common SPI {@link FileBizZipSource}, FileController GET /api/file/zip?biz=kbfile 委托。
 *
 * <p>闸与单件下载同源: 行 live (KBF-0003) → {@link KbFileAssignGate#canRead} 会话判定
 * (越权 AUTH-403 信封, 照 FileController.download 先例) → 有 path 附件为空 KBF-0005。
 * 全部附件在响应开始前预解析 (RelPathGuard 形状闸 + 缺件 FILE-0001 与单件同语义,
 * 错误都折在头提交前); 体 = StreamingResponseBody 流式 zip (ZipOutputStream 直包响应流,
 * 边压边发内存 O(1), 百件大包不落堆 —— 替代内存 byte[] 直出)。流中磁盘 IO 失败响应已提交,
 * 异常上抛由容器断流留痕 (信封折不了, 属已知边界)。条目名 = 用户视角原名, 重名追加序号不覆盖。</p>
 */
@Component
@RequiredArgsConstructor
public class KbFileZipSource implements FileBizZipSource {

    private final KbFileMapper mapper;
    private final KbFileAssignGate assignGate;
    private final FileStore store;

    @Override
    public String biz() {
        return FileConstants.BIZ_KBFILE;
    }

    @Override
    public ResponseEntity<StreamingResponseBody> zip(String id) {
        long rowId = hasText(id) ? Long.parseLong(trim(id)) : 0L;
        KbFileEntity row = KbFileErrorCode.NOT_FOUND.require(mapper.selectById(rowId));
        if (!assignGate.canRead(row, assignGate.context())) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        List<KbFileItemView> files = KbFileMapping.files(row.getFiles()).stream()
                .filter(f -> hasText(f.path())).toList();
        if (files.isEmpty()) {
            throw KbFileErrorCode.NO_FILES.of();
        }
        // 盲审 P1: 树文件锁闸逐件同源 (影子 kb_file 行打包同样不能绕过锁根子树密码)
        for (KbFileItemView f : files) {
            if (Boolean.FALSE.equals(assignGate.treeGate(f.path()))) {
                throw CommonErrorCode.FORBIDDEN.of();
            }
        }
        // 预解析全部件: 缺件/形状不符在响应开始前折 FILE-0001, 不写半包再失败
        List<FileStore.StoredFile> resolved = files.stream().map(f -> store.resolve(f.path())).toList();
        StreamingResponseBody body = out -> {
            try (ZipOutputStream zout = new ZipOutputStream(out)) {
                Set<String> used = new HashSet<>();
                for (int i = 0; i < files.size(); i++) {
                    zout.putNextEntry(new ZipEntry(uniqueName(files.get(i).name(), used)));
                    Files.copy(resolved.get(i).path(), zout);
                    zout.closeEntry();
                }
            }
        };
        return DownloadSupport.attachmentStream(row.getTitle() + KbFileConstants.ZIP_SUFFIX,
                MediaType.parseMediaType(FileConstants.MIME_ZIP), body);
    }

    /** 条目名去重: 重名在扩展名前插「 (n)」(a.pdf → a (1).pdf), 保住每个附件不被覆盖 */
    private static String uniqueName(String name, Set<String> used) {
        String candidate = hasText(name) ? name : FileConstants.UNTITLED;
        int dot = candidate.lastIndexOf('.');
        String stem = dot > 0 ? candidate.substring(0, dot) : candidate;
        String ext = dot > 0 ? candidate.substring(dot) : EMPTY;
        for (int n = 1; !used.add(candidate); n++) {
            candidate = String.format(KbFileConstants.ZIP_DEDUP_TEMPLATE, stem, n, ext);
        }
        return candidate;
    }
}
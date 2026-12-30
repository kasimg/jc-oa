package com.jc.oa.ocr.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.util.ImageJpegUtils;
import com.jc.oa.ocr.OcrConstants;
import com.jc.oa.ocr.OcrErrorCode;
import com.jc.oa.ocr.OcrProps;
import com.jc.oa.ocr.dto.OcrExtractRequest;
import com.jc.oa.ocr.dto.OcrExtractView;
import com.jc.oa.ocr.parser.OcrDocParser;
import com.jc.oa.ocr.parser.OcrParserCatalog;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 通用图片识别提取编排 (跨域门面: 消费端点住归属域): 类型 → 注册表取定义 → 校验调用方关联域图片附件 →
 * 读盘压缩 → GLM 视觉 → 清洗 → 只保留声明字段 (缺口进 missing)。识别只出「建议值」, 落库走各域既有写链 (人工确认)。
 * 识别只认调用方钉死的关联域已传附件: 一份图两用 (挂附件组 + 送识别), 也防拿识别端点跨域白嫖识别 ——
 * 关联域由端点按自身权限点传入 (2026-11-07 期3包H: ocr 不认业务域, 原写死 supplier 改由供应商端点传)。
 */
@Service
@RequiredArgsConstructor
public class OcrExtractService {

    private final OcrParserCatalog catalog;
    private final GlmVisionService glm;
    private final FileStore store;
    private final OcrProps ocrProps;

    /** biz = 允许识别的附件关联域 (FileStore 路径首段, 端点按自身权限点钉死传入); 判定序不变: OCR-0002 → 0001 → 0004 */
    public OcrExtractView extract(OcrExtractRequest req, String biz) {
        OcrDocParser parser = catalog.require(req.type());
        if (!glm.enabled()) {
            throw OcrErrorCode.DISABLED.of();
        }
        requireImageOf(biz, req.path());
        // 压图走 common 单源 ImageJpegUtils (与打卡同款); orientation 传 1 = 不转正 ——
        // web 上传拿不到 EXIF 方向, 歪图交给视觉模型, 认不出折 missing 手填
        byte[] jpeg = ImageJpegUtils.jpeg(readBytes(req.path()), ocrProps.sendMaxPx(), 1)
                .orElseThrow(OcrErrorCode.FILE_NOT_IMAGE::of);
        Map<String, String> cleaned = parser.normalize(glm.extract(jpeg, parser.guide()).fields());
        return view(parser, cleaned);
    }

    /** 识别只认指定关联域 + 图片扩展 (第一版不收 PDF; 缺文件由 store.resolve 折 FILE-0001; biz 空 = 一律拒) */
    private static void requireImageOf(String biz, String path) {
        if (!bizOf(path).equals(biz)
                || !OcrConstants.IMAGE_EXTS.contains(extOf(path))) {
            throw OcrErrorCode.FILE_NOT_IMAGE.of();
        }
    }

    /** 关联域 = 路径首段 (FileStore 唯一生成形状 <biz>/yyyyMM/件名); 缺分隔 = 无关联 */
    private static String bizOf(String path) {
        if (path == null) {
            return EMPTY;
        }
        int slash = path.indexOf(OcrConstants.SEP_PATH);
        return slash < 0 ? path : path.substring(0, slash);
    }

    /** 小写裸扩展名 (无点/非法 = 空串, 白名单外同拒) */
    private static String extOf(String path) {
        if (path == null) {
            return EMPTY;
        }
        int dot = path.lastIndexOf(OcrConstants.SEP_DOT);
        return dot < 0 || dot == path.length() - 1 ? EMPTY
                : path.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private byte[] readBytes(String path) {
        try {
            return Files.readAllBytes(store.resolve(path).path());
        } catch (IOException e) {
            throw OcrErrorCode.FILE_NOT_IMAGE.of();
        }
    }

    /** 只保留声明键里有值的 (防模型多吐); 没识别到的进 missing (前端提示手填) */
    private static OcrExtractView view(OcrDocParser parser, Map<String, String> cleaned) {
        Map<String, String> fields = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (String key : parser.fieldKeys()) {
            String value = OaTexts.trim(cleaned.get(key));
            if (OaTexts.hasText(value)) {
                fields.put(key, value);
            } else {
                missing.add(key);
            }
        }
        return new OcrExtractView(parser.type(), fields, missing);
    }
}

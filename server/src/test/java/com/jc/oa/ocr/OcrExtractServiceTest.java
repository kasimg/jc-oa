package com.jc.oa.ocr;

import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.file.FileErrorCode;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.web.BizException;
import com.jc.oa.ocr.dto.OcrExtractRequest;
import com.jc.oa.ocr.dto.OcrExtractView;
import com.jc.oa.ocr.OcrProps;
import com.jc.oa.ocr.parser.OcrParserCatalog;
import com.jc.oa.ocr.dto.GlmExtractResult;
import com.jc.oa.ocr.service.GlmVisionService;
import com.jc.oa.ocr.service.OcrExtractService;
import com.jc.oa.ar.parser.InvoiceOcrParser;
import com.jc.oa.supplier.parser.BusinessLicenseParser;
import com.jc.oa.supplier.parser.LegalIdBackParser;
import com.jc.oa.supplier.parser.LegalIdFrontParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 识别编排: 未配 key 折 OCR-0001 / 非 supplier 域与 PDF 路径折 OCR-0004 /
 * 缺文件透传 FILE-0001 / 正常链只保留声明键 (模型多吐的 junk 被裁) + 缺口进 missing。
 * GLM 客户端全程打桩, 零外呼。
 */
class OcrExtractServiceTest {

    @TempDir
    Path tempDir;

    private FileStore store;
    private GlmVisionService glm;
    private OcrExtractService service;

    @BeforeEach
    void setUp() {
        store = mock(FileStore.class);
        glm = mock(GlmVisionService.class);
        service = new OcrExtractService(new OcrParserCatalog(List.of(
                new BusinessLicenseParser(), new LegalIdFrontParser(), new LegalIdBackParser(),
                new InvoiceOcrParser())), glm, store,
                new OcrProps(1600, 5000, 60000));
    }

    /** 造一张真 JPEG (解码闸要吃真图); 内容无所谓 —— GLM 已打桩 */
    private static byte[] jpegBytes() throws Exception {
        BufferedImage image = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", bytes);
        return bytes.toByteArray();
    }

    private Path stored(String name, byte[] content) throws Exception {
        Path file = tempDir.resolve(name);
        Files.write(file, content);
        return file;
    }

    @Test
    @DisplayName("未配 key: 折 OCR-0001, 明确报错不静默")
    void disabledFoldsToOcr0001() {
        when(glm.enabled()).thenReturn(false);
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("business-license", "supplier/202610/a.jpg"), FileConstants.BIZ_SUPPLIER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0001"));
    }

    @Test
    @DisplayName("跨域 path (非 supplier 首段) 折 OCR-0004, 防持点账号白嫖识别别域文件")
    void crossDomainPathRejected() {
        when(glm.enabled()).thenReturn(true);
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("business-license", "contract/202610/a.jpg"), FileConstants.BIZ_SUPPLIER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0004"));
    }

    @Test
    @DisplayName("PDF 不识别 (第一版只收图), 文案指向转图")
    void pdfRejected() {
        when(glm.enabled()).thenReturn(true);
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("business-license", "supplier/202610/a.pdf"), FileConstants.BIZ_SUPPLIER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0004"));
    }

    @Test
    @DisplayName("缺文件: store.resolve 的 FILE-0001 原样透传")
    void missingFileFoldsToFileLost() {
        when(glm.enabled()).thenReturn(true);
        when(store.resolve("supplier/202610/gone.jpg")).thenThrow(FileErrorCode.LOST.of());
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("business-license", "supplier/202610/gone.jpg"), FileConstants.BIZ_SUPPLIER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("FILE-0001"));
    }

    @Test
    @DisplayName("ar 域发票识别正常链: biz=ar 图片通过, 只保留声明键 + 缺口进 missing")
    void arInvoiceHappyPath() throws Exception {
        when(glm.enabled()).thenReturn(true);
        byte[] jpeg = jpegBytes();
        Path file = stored("inv.jpg", jpeg);
        when(store.resolve("ar/202612/inv.jpg"))
                .thenReturn(new FileStore.StoredFile(file, "inv.jpg", jpeg.length));
        when(glm.extract(any(), anyString())).thenReturn(new GlmExtractResult(Map.ofEntries(
                Map.entry("invoiceNo", " 2231 2000 0000 1234 5678 "),
                Map.entry("issuedOn", "2026年11月15日"),
                Map.entry("buyerName", " 北京快手科技有限公司 "),
                Map.entry("buyerTaxId", " 9111 0000 ma00 0000 1a "),
                Map.entry("sellerName", " 开票主体有限公司 "),
                Map.entry("sellerTaxId", " 9111 0000 ma00 0000 2b "),
                Map.entry("type", "增值税专用发票"),
                Map.entry("amountExcl", "¥1,207.08元"),
                Map.entry("taxAmount", "¥73.42元"),
                Map.entry("amount", "¥1,280.50元"),
                Map.entry("tax", "6%"),
                Map.entry("junk", "模型多嘴的字段"))));
        OcrExtractView out = service.extract(
                new OcrExtractRequest("sales-invoice", "ar/202612/inv.jpg"), FileConstants.BIZ_AR);
        assertThat(out.type()).isEqualTo("sales-invoice");
        assertThat(out.fields())
                .containsEntry("invoiceNo", "22312000000012345678")
                .containsEntry("issuedOn", "2026-11-15")
                .containsEntry("buyerName", "北京快手科技有限公司")
                .containsEntry("buyerTaxId", "91110000MA0000001A")
                .containsEntry("sellerName", "开票主体有限公司")
                .containsEntry("sellerTaxId", "91110000MA0000002B")
                .containsEntry("type", "专票")
                .containsEntry("amountExcl", "1207.08")
                .containsEntry("taxAmount", "73.42")
                .containsEntry("amount", "1280.50")
                .containsEntry("tax", "6%")
                .doesNotContainKey("junk");
        assertThat(out.missing()).isEmpty();
    }

    @Test
    @DisplayName("ar 域识别拒别域/PDF path: 折 OCR-0004, 防持点账号跨域白嫖识别")
    void arRejectsForeignOrPdfPath() {
        when(glm.enabled()).thenReturn(true);
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("sales-invoice", "supplier/202612/a.jpg"), FileConstants.BIZ_AR))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0004"));
        assertThatThrownBy(() -> service.extract(
                new OcrExtractRequest("sales-invoice", "ar/202612/a.pdf"), FileConstants.BIZ_AR))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("OCR-0004"));
    }

    @Test
    @DisplayName("正常链: 压缩→GLM→清洗→只保留声明键, 多吐的 junk 被裁, 缺口进 missing")
    void happyPathKeepsDeclaredKeysOnly() throws Exception {
        when(glm.enabled()).thenReturn(true);
        byte[] jpeg = jpegBytes();
        Path file = stored("a.jpg", jpeg);
        when(store.resolve("supplier/202610/a.jpg"))
                .thenReturn(new FileStore.StoredFile(file, "a.jpg", jpeg.length));
        when(glm.extract(any(), anyString())).thenReturn(new GlmExtractResult(Map.of(
                "name", "  数点科技有限公司 ",
                "usci", "911100MA0X2K",
                "junk", "模型多嘴的字段")));
        OcrExtractView out = service.extract(new OcrExtractRequest("business-license", "supplier/202610/a.jpg"), FileConstants.BIZ_SUPPLIER);
        assertThat(out.type()).isEqualTo("business-license");
        assertThat(out.fields()).containsOnlyKeys("name", "usci")
                .containsEntry("name", "数点科技有限公司");
        assertThat(out.missing()).containsExactly("legal", "capital", "foundedAt", "regAddr", "licenseExp");
    }
}

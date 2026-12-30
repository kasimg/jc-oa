package com.jc.oa.common.util;

import com.jc.oa.common.base.OaConstants;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Iterator;
import java.util.Optional;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 通用图像变换 (纯 JDK ImageIO, 不引第三方库): 解码 → EXIF 方向转正 → 等比缩放到长边上限 → 重编 JPEG。
 * 两处消费: ① 打卡域云端比对/缩略图 (640px/320px, EXIF 来自拍照端信号); ② OCR 域送识别前压图
 * (长边 1600px, web 上传无 EXIF 方向, orientation 传 1 = 不转正, 歪图交给视觉模型)。
 * 读不开/写不出 (非图片、损坏、编码器缺失) 一律返回 empty —— 调用方按各自语义降级。
 */
public final class ImageJpegUtils {

    private ImageJpegUtils() {
    }

    /** 源图 → 转正 + 缩放 + JPEG 字节; 任一步失败 = empty */
    public static Optional<byte[]> jpeg(byte[] source, int maxPx, int orientation) {
        BufferedImage decoded = decode(source);
        if (decoded == null) {
            return Optional.empty();
        }
        return encode(scale(rotate(decoded, orientation), maxPx));
    }

    private static BufferedImage decode(byte[] source) {
        if (source == null || source.length == 0) {
            return null;
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(source));
        } catch (Exception e) {
            return null; // swallow-ok: 非图片/损坏图读不开返回 null, 调用方按各自语义降级
        }
    }

    /** EXIF orientation: 3=180° / 6=顺时针 90° / 8=逆时针 90°; 其余 (含镜像族) 不转, 保持原图 */
    private static BufferedImage rotate(BufferedImage src, int orientation) {
        double radians = switch (orientation) {
            case 3 -> Math.PI;
            case 6 -> Math.PI / 2;
            case 8 -> -Math.PI / 2;
            default -> 0;
        };
        if (radians == 0) {
            return src;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        boolean quarter = orientation == 6 || orientation == 8;
        BufferedImage out = canvas(quarter ? h : w, quarter ? w : h);
        Graphics2D g = out.createGraphics();
        AffineTransform at = new AffineTransform();
        if (orientation == 6) {
            at.translate(h, 0);
        } else if (orientation == 8) {
            at.translate(0, w);
        } else {
            at.translate(w, h);
        }
        at.rotate(radians);
        g.drawImage(src, at, null);
        g.dispose();
        return out;
    }

    private static BufferedImage scale(BufferedImage src, int maxPx) {
        int w = src.getWidth();
        int h = src.getHeight();
        int longest = Math.max(w, h);
        if (longest <= maxPx) {
            return src;
        }
        int nw = Math.max(1, (int) Math.round(w * (double) maxPx / longest));
        int nh = Math.max(1, (int) Math.round(h * (double) maxPx / longest));
        BufferedImage out = canvas(nw, nh);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    /** 白底 RGB 画布 (JPEG 无 alpha, 透明 PNG 直接转会出现黑底) */
    private static BufferedImage canvas(int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.dispose();
        return out;
    }

    private static Optional<byte[]> encode(BufferedImage image) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(OaConstants.IMAGE_FORMAT_JPEG);
        if (!writers.hasNext()) {
            return Optional.empty();
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(OaConstants.JPEG_QUALITY_PERCENT / 100f);
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (Exception e) {
            return Optional.empty(); // swallow-ok: JPEG 重编失败返回 empty, 调用方按各自语义降级
        } finally {
            writer.dispose();
        }
        return Optional.of(bytes.toByteArray());
    }
}

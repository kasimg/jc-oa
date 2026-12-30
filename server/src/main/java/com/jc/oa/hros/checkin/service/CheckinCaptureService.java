package com.jc.oa.hros.checkin.service;

import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.FACE_BASELINE_CREATED;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.FACE_MISMATCH;
import static com.jc.oa.hros.checkin.enums.CheckinReasonEnum.LIVENESS_FAIL;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.util.ImageJpegUtils;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinErrorCode;
import com.jc.oa.hros.checkin.entity.CheckinFaceEntity;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import com.jc.oa.hros.checkin.factory.CheckinFactory;
import com.jc.oa.hros.checkin.mapper.CheckinFaceMapper;
import com.jc.oa.hros.checkin.util.CheckinExifParser;
import com.jc.oa.hros.checkin.util.CheckinGeoUtils.GeoPoint;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 打卡采集服务 (V186 自写服务拆出, 降 FileLength): 照片闸 → 原图落盘 → EXIF + 缩略图 →
 * 人脸段 (底片采集/1:1 比对) + 活体段。判定引擎与落表仍在 CheckinWriteService ——
 * 本类只产「一次采集的全部物证与结论」, 不判不落流水行。
 *
 * <p>通道不可用/照片解不开/底片读不到/云端失败 = 空结论不挡打卡 (技术故障降级放行,
 * 误伤成本高于放过); 未达阈值/活体未过 = 追加拒绝原因。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckinCaptureService {

    /** 一次采集的全部产出 (物证路径 + EXIF 坐标 + 人脸/活体结论; extra = 需追加进判定原因集) */
    public record Capture(String storedPath, String thumbPath, GeoPoint exifGps,
            BigDecimal faceSimilarity, Boolean facePass, CheckinReasonEnum faceExtra,
            Boolean livenessPass, CheckinReasonEnum livenessExtra) {

        /** 免拍配置下的空采集 (2026-11-25 拍照配置化刀: 无照片时人脸/活体/EXIF 全空结论) */
        public static Capture empty() {
            return new Capture(null, null, null, null, null, null, null, null);
        }
    }

    /** 人脸段结论 (extra = 需追加进原因集合的枚举; 无 = null) */
    private record FaceOutcome(BigDecimal similarity, Boolean pass, CheckinReasonEnum extra) {

        private static final FaceOutcome NONE = new FaceOutcome(null, null, null);
    }

    /** 活体段结论 (pass = 三态: true/false/null 不参与; extra 同人脸段) */
    private record LivenessOutcome(Boolean pass, CheckinReasonEnum extra) {

        private static final LivenessOutcome NONE = new LivenessOutcome(null, null);
    }

    private final CheckinFaceProvider faceProvider;
    private final CheckinQueryService queryService;
    private final CheckinFaceMapper faceMapper;
    private final CheckinFactory factory;
    private final FileStore fileStore;

    /** 采集主链: 照片闸 → 落原图 → EXIF + 缩略图 → 人脸/活体段 (首拍自动采集底片) */
    public Capture capture(long employeeId, MultipartFile photo) {
        String ext = requirePhotoExt(photo);
        byte[] bytes = readPhoto(photo);
        FileStore.Stored stored = fileStore.store(CheckinConstants.BIZ, photo);
        log.info(CheckinConstants.LOG_PHOTO_STORED, stored.path(), bytes.length, ext);
        CheckinExifParser.Exif exif = CheckinExifParser.read(bytes);
        if (exif == null) {
            log.info(CheckinConstants.LOG_EXIF_NONE, stored.path());
        }
        int orientation = exif == null ? 0 : exif.orientation();
        String thumbPath = thumbnail(stored.path(), bytes, orientation);
        FaceOutcome face = face(employeeId, stored.path(),
                derived(bytes, CheckinConstants.FACE_IMAGE_MAX_PX, orientation, stored.path()));
        LivenessOutcome liveness = liveness(
                derived(bytes, CheckinConstants.LIVENESS_IMAGE_MAX_PX, orientation, stored.path()));
        return new Capture(stored.path(), thumbPath, exif == null ? null : exif.gps(),
                face.similarity(), face.pass(), face.extra(),
                liveness.pass(), liveness.extra());
    }

    /** 人脸段: 无底片=首次采集留痕; 有底片=1:1 比对未达阈值追加 FACE_MISMATCH。 */
    private FaceOutcome face(long employeeId, String photoPath, Optional<byte[]> candidate) {
        if (!faceProvider.available()) {
            log.debug(CheckinConstants.LOG_FACE_DISABLED);
            return FaceOutcome.NONE;
        }
        if (candidate.isEmpty()) {
            return FaceOutcome.NONE;
        }
        CheckinFaceEntity baseline = queryService.faceOf(employeeId);
        if (baseline == null) {
            return enroll(employeeId, photoPath, candidate.get());
        }
        Optional<byte[]> stored = readBaseline(baseline.getFilePath());
        if (stored.isEmpty()) {
            return FaceOutcome.NONE;
        }
        Optional<BigDecimal> similarity = faceProvider.compare(stored.get(), candidate.get());
        if (similarity.isEmpty()) {
            return FaceOutcome.NONE;
        }
        boolean pass = faceProvider.pass(similarity.get());
        return new FaceOutcome(similarity.get(), pass, pass ? null : FACE_MISMATCH);
    }

    /** 活体段: 开关开 + 可用且照片可解才判; false = LIVENESS_FAIL 拒绝; 关/不提供/失败 = 空结论不挡打卡 (V299)。 */
    private LivenessOutcome liveness(Optional<byte[]> candidate) {
        if (!queryService.livenessRequired() || !faceProvider.available() || candidate.isEmpty()) {
            return LivenessOutcome.NONE;
        }
        Optional<Boolean> flag = faceProvider.detectLiveness(candidate.get());
        if (flag.isEmpty()) {
            return LivenessOutcome.NONE;
        }
        boolean pass = flag.get();
        return new LivenessOutcome(pass, pass ? null : LIVENESS_FAIL);
    }

    /** 首次采集底片: 本次照片的比对规格件落盘 + 底片行入库 (同事务; 失败不挡打卡) */
    private FaceOutcome enroll(long employeeId, String photoPath, byte[] candidate) {
        try {
            String path = fileStore.writeDerived(derivedPath(photoPath, CheckinConstants.SUFFIX_FACE),
                    candidate);
            faceMapper.insert(factory.face(employeeId, path));
            log.info(CheckinConstants.LOG_BASELINE_CREATED, employeeId, path);
            return new FaceOutcome(null, null, FACE_BASELINE_CREATED);
        } catch (RuntimeException e) {
            log.warn(CheckinConstants.LOG_BASELINE_UNREADABLE, e.getMessage());
            return FaceOutcome.NONE;
        }
    }

    private Optional<byte[]> readBaseline(String relPath) {
        try {
            return Optional.of(Files.readAllBytes(fileStore.resolve(relPath).path()));
        } catch (IOException | RuntimeException ignored) {
            log.warn(CheckinConstants.LOG_BASELINE_UNREADABLE, relPath);
            return Optional.empty();
        }
    }

    /** 照片规格件: 比对 640 / 活体 1080 (压 640 洗掉翻拍纹理, 见 LIVENESS_IMAGE_MAX_PX 注释) */
    private Optional<byte[]> derived(byte[] bytes, int maxPx, int orientation, String photoPath) {
        Optional<byte[]> image = ImageJpegUtils.jpeg(bytes, maxPx, orientation);
        if (image.isEmpty()) {
            log.warn(CheckinConstants.LOG_FACE_IMAGE_FAILED, photoPath);
        }
        return image;
    }

    /** 缩略图 (列表展示用); 生成失败 = 只存原图 (缩略图路径 null) */
    private String thumbnail(String photoPath, byte[] bytes, int orientation) {
        Optional<byte[]> thumb = ImageJpegUtils.jpeg(bytes, CheckinConstants.THUMB_MAX_PX, orientation);
        if (thumb.isEmpty()) {
            log.warn(CheckinConstants.LOG_THUMB_FAILED, photoPath);
            return null;
        }
        try {
            return fileStore.writeDerived(derivedPath(photoPath, CheckinConstants.SUFFIX_THUMB), thumb.get());
        } catch (RuntimeException e) {
            log.warn(CheckinConstants.LOG_THUMB_FAILED, e.getMessage());
            return null;
        }
    }

    /** 派生件路径: 原路径去扩展名 + 后缀 + .jpg (形状仍在 FileStore REL_PATH 内) */
    private String derivedPath(String photoPath, String suffix) {
        int dot = photoPath.lastIndexOf('.');
        String base = dot > 0 ? photoPath.substring(0, dot) : photoPath;
        return String.format(CheckinConstants.TEXT_THUMB_PATH, base, suffix,
                CheckinConstants.IMAGE_EXT);
    }

    /** 照片必填 + 扩展名白名单 (只收 jpg/jpeg/png) */
    private String requirePhotoExt(MultipartFile photo) {
        if (photo == null) {
            throw CheckinErrorCode.PHOTO_REQUIRED.of();
        }
        if (photo.isEmpty()) {
            throw CheckinErrorCode.PHOTO_REQUIRED.of();
        }
        String ext = extension(photo.getOriginalFilename());
        if (!CheckinConstants.PHOTO_EXTS.contains(ext)) {
            throw CheckinErrorCode.PHOTO_TYPE_INVALID.of();
        }
        return ext;
    }

    private byte[] readPhoto(MultipartFile photo) {
        try {
            return photo.getBytes();
        } catch (IOException e) {
            throw CheckinErrorCode.PHOTO_UNREADABLE.of();
        }
    }

    /** 文件名裸扩展名 (小写; 无/非法 = 空串 → 白名单外) */
    private String extension(String name) {
        String raw = OaTexts.trim(name);
        int dot = raw.lastIndexOf('.');
        return dot < 0 ? OaConstants.EMPTY : raw.substring(dot + 1).toLowerCase();
    }
}

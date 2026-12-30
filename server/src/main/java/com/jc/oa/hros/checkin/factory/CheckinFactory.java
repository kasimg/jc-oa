package com.jc.oa.hros.checkin.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.entity.CheckinFaceEntity;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 打卡域实体造行单源 (红线 E20: new + set 住 factory/)。
 * 审计列 (created_by/created_at) 由 MetaObjectHandler 填; checkin_time/work_date 取服务端时钟
 * (客户端时间只入 signals 留证, 禁参与归属日判定)。append-only: 本类不造更新路径。
 */
@Component
public class CheckinFactory {

    /**
     * 打卡记录行: 判定结论/原因/最近点位/照片路径/人脸与活体结论一次性落齐。
     *
     * @param signalsJson 客户端信号快照 (已解析过的归一 JSON)
     * @param verdict     判定引擎结果 (人脸段/活体段追加后已重算过结论)
     */
    public CheckinRecordEntity record(long employeeId, CheckinSignalInput signal,
            CheckinJudgeResult verdict, String signalsJson, String photoPath, String thumbPath,
            String ip, BigDecimal faceSimilarity, Boolean facePass, Boolean livenessPass) {
        CheckinRecordEntity entity = new CheckinRecordEntity();
        entity.setEmployeeId(employeeId);
        entity.setCheckinType(signal.punchType());
        entity.setCheckinTime(OaTime.now());
        entity.setWorkDate(OaTime.today());
        entity.setCardPointId(verdict.cardPointId());
        entity.setDistanceM(verdict.distanceM());
        entity.setLat(signal.lat());
        entity.setLng(signal.lng());
        entity.setAccuracyM(signal.accuracy());
        entity.setCoordType(signal.coordType());
        entity.setLocSource(signal.locSource());
        entity.setLocTime(locTime(signal.locTime()));
        entity.setDeviceId(signal.deviceId());
        entity.setIp(ip);
        entity.setTimeSkewSec(verdict.timeSkewSec());
        entity.setSignals(signalsJson);
        entity.setResult(verdict.result());
        entity.setReasons(reasons(verdict.reasons()));
        entity.setPhotoPath(photoPath);
        entity.setThumbPath(thumbPath);
        entity.setFaceSimilarity(faceSimilarity);
        entity.setFacePass(facePass);
        entity.setLivenessPass(livenessPass);
        return entity;
    }

    /** 人脸底片行 (首次打卡自动采集; 换底片由管理端走软删旧行 + 插新行) */
    public CheckinFaceEntity face(long employeeId, String filePath) {
        CheckinFaceEntity entity = new CheckinFaceEntity();
        entity.setEmployeeId(employeeId);
        entity.setFilePath(filePath);
        return entity;
    }

    /** 原因集合 → JSONB 数组 (码值落库, 词面改文案不动历史) */
    private String reasons(List<CheckinReasonEnum> reasons) {
        return OaJsonb.write(reasons.stream().map(CheckinReasonEnum::code).toList());
    }

    /** 客户端定位时刻 (仅留证): 认 ISO 带偏移 / ISO 本地时间两种; 都解析不了 = null, 不挡打卡 */
    private LocalDateTime locTime(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        String value = OaTexts.trim(raw);
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(OaTime.ZONE).toLocalDateTime();
        } catch (DateTimeParseException ignored) { // swallow-ok: 定位时刻留证字段两级降级解析 (偏移形失败再试本地形), 均不可折折 null 不挡打卡
            return OaTime.parseDateTime(value);
        }
    }
}

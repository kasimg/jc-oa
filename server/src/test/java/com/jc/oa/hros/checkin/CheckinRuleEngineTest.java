package com.jc.oa.hros.checkin.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinProps;
import com.jc.oa.hros.checkin.dto.CheckinJudgeInput;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 打卡判定引擎纯函数单测: 瞬移规则的命中/放行/不判三态, 加范围/精度/环境烟囱例钉住引擎整体行为未漂移
 * (期2 包A 换窗口 record 入参); V297 WiFi 刀新增 WiFi 匹配系列 (命中豁免定位类规则 / 未命中回落距离链 /
 * 防伪规则不豁免 / 占位 MAC 与孤儿 WiFi 边界)。
 */
class CheckinRuleEngineTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 29, 9, 0, 0);

    /** 引擎 (阈值 = 配置默认值同组显式值) */
    private static CheckinRuleEngine engine() {
        return new CheckinRuleEngine(new CheckinProps(new BigDecimal("100"), 120, 60, 3L, 500,
                300, 300, new BigDecimal("0.92")));
    }

    /** 种子打卡点 (V173 公司总部占位坐标, GCJ02; 窗口 CardPointRow) */
    private static List<AttendanceCheckinQuery.CardPointRow> point() {
        return List.of(new AttendanceCheckinQuery.CardPointRow(1L, "公司总部", null, 200,
                new BigDecimal("119.505296"), new BigDecimal("32.213621")));
    }

    /** 挂点 WiFi 台账 (mac 小写冒号; 归一比对基准) */
    private static List<AttendanceCheckinQuery.CardWifiRow> wifis() {
        return List.of(new AttendanceCheckinQuery.CardWifiRow(1L, "公司WiFi", "aa:bb:cc:dd:ee:ff"));
    }

    /** 在打卡点上的合法信号 (gcj02 原样用, 精度好, 无环境旗标, 无 WiFi) */
    private static CheckinSignalInput signalAtPoint() {
        return new CheckinSignalInput(1, new BigDecimal("32.213621"), new BigDecimal("119.505296"),
                new BigDecimal("20"), "gcj02", null, null, null, false, false, false, null, "dev-a",
                null, null);
    }

    /** WiFi 信号 (坐标可空 = 无定位轨; 精度随坐标有无) */
    private static CheckinSignalInput wifiSignal(BigDecimal lat, BigDecimal lng, String bssid) {
        return new CheckinSignalInput(1, lat, lng, lat == null ? null : new BigDecimal("20"),
                "gcj02", null, null, null, false, false, false, null, "dev-a", null, bssid);
    }

    private static CheckinJudgeInput ctx(BigDecimal lastLat, BigDecimal lastLng,
            LocalDateTime lastTime) {
        return new CheckinJudgeInput(NOW, "dev-a", 0L, lastLat, lastLng, lastTime);
    }

    @Test
    @DisplayName("范围/精度/环境全绿且无历史 = 通过, 零原因")
    void cleanSignalPasses() {
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
        assertThat(result.reasons()).isEmpty();
        assertThat(result.cardPointId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("超出点位半径 = FIELD_WORK 留痕放行 (2026-11-25 外勤刀: 出圈不再拒, 必拍由写服务兜底)")
    void outOfRangeFieldWorkPasses() {
        // 距点位约 15km 的坐标 (同市另一端)
        CheckinSignalInput signal = new CheckinSignalInput(1, new BigDecimal("32.100000"),
                new BigDecimal("119.400000"), new BigDecimal("20"), "gcj02", null, null, null,
                false, false, false, null, "dev-a", null, null);
        CheckinJudgeResult result = engine().evaluate(signal, point(), List.of(),
                ctx(null, null, null), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.FIELD_WORK);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
    }

    @Test
    @DisplayName("瞬移: 上次在千里外 10 分钟前打卡, 折算速度超 300km/h = 可疑")
    void teleportHit() {
        // 北京坐标 (距种子点 >1000km), 10 分钟前打卡 → 远超 300km/h
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(new BigDecimal("39.904200"), new BigDecimal("116.407396"),
                        NOW.minusSeconds(600)), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.TELEPORT);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_SUSPICIOUS);
    }

    @Test
    @DisplayName("同点短间隔重打 = 零位移不判瞬移 (正常上下班补卡)")
    void sameSpotShortGapNotTeleport() {
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(new BigDecimal("32.213621"), new BigDecimal("119.505296"),
                        NOW.minusSeconds(600)), null);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.TELEPORT);
    }

    @Test
    @DisplayName("合理移动速度 (3km/10min ≈ 18km/h) 不判瞬移 (外勤跑动)")
    void reasonableSpeedNotTeleport() {
        // 距点位约 3km
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(new BigDecimal("32.187000"), new BigDecimal("119.480000"),
                        NOW.minusSeconds(600)), null);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.TELEPORT);
    }

    @Test
    @DisplayName("上次坐标缺失 / 时长非正 / 本次无定位 = 不判瞬移 (不误伤)")
    void teleportSkippedWhenContextMissing() {
        CheckinRuleEngine engine = engine();
        // 无历史
        assertThat(engine.evaluate(signalAtPoint(), point(), List.of(),
                ctx(null, null, NOW.minusSeconds(600)), null).reasons())
                .doesNotContain(CheckinReasonEnum.TELEPORT);
        // 时刻在未来 (时长非正)
        assertThat(engine.evaluate(signalAtPoint(), point(), List.of(),
                ctx(new BigDecimal("32.213621"), new BigDecimal("119.505296"), NOW.plusSeconds(60)),
                null).reasons()).doesNotContain(CheckinReasonEnum.TELEPORT);
        // 本次定位缺失 (LOCATION_INVALID, 瞬移无从算起)
        CheckinSignalInput noFix = new CheckinSignalInput(1, null, null, null, "gcj02", null,
                null, null, false, false, false, null, "dev-a", null, null);
        assertThat(engine.evaluate(noFix, point(), List.of(),
                ctx(new BigDecimal("39.904200"), new BigDecimal("116.407396"), NOW.minusSeconds(600)),
                null).reasons()).doesNotContain(CheckinReasonEnum.TELEPORT);
    }

    @Test
    @DisplayName("打卡间隔: 距上一条不足 5 分钟 = TOO_FREQUENT 拒绝 (V186 新规则)")
    void tooFrequentRejects() {
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(null, null, NOW.minusSeconds(60)), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.TOO_FREQUENT);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_REJECT);
    }

    @Test
    @DisplayName("打卡间隔边界: 满 5 分钟整 = 放行 (企微「间隔 5 分钟」同口径)")
    void intervalBoundaryPasses() {
        CheckinJudgeResult result = engine().evaluate(signalAtPoint(), point(), List.of(),
                ctx(new BigDecimal("32.213621"), new BigDecimal("119.505296"),
                        NOW.minusSeconds(300)), null);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.TOO_FREQUENT);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.TELEPORT);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
    }

    @Test
    @DisplayName("模拟定位旗标 = MOCK_LOCATION 可疑 (烟囱: 环境规则未漂移)")
    void mockFlagSuspicious() {
        CheckinSignalInput signal = new CheckinSignalInput(1, new BigDecimal("32.213621"),
                new BigDecimal("119.505296"), new BigDecimal("20"), "gcj02", null, null, null,
                true, false, false, null, "dev-a", null, null);
        CheckinJudgeResult result = engine().evaluate(signal, point(), List.of(),
                ctx(null, null, null), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.MOCK_LOCATION);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_SUSPICIOUS);
    }

    // ==== V297 WiFi 匹配系列 ====

    @Test
    @DisplayName("✓1 WiFi 命中 + 无定位 = 通过, WIFI_MATCHED 留痕, 豁免 LOCATION_INVALID/精度缺失, distanceM=null")
    void wifiMatchPassesWithoutLocation() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "aa:bb:cc:dd:ee:ff"), point(), wifis(),
                ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
        assertThat(result.reasons()).contains(CheckinReasonEnum.WIFI_MATCHED);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.LOCATION_INVALID,
                CheckinReasonEnum.ACCURACY_MISSING);
        assertThat(result.cardPointId()).isEqualTo(1L);
        assertThat(result.distanceM()).isNull();
    }

    @Test
    @DisplayName("✓2 WiFi 命中 + 在半径内 = 通过, 无 FIELD_WORK")
    void wifiMatchInRange() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(new BigDecimal("32.213621"), new BigDecimal("119.505296"), "aa:bb:cc:dd:ee:ff"),
                point(), wifis(), ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
        assertThat(result.reasons()).contains(CheckinReasonEnum.WIFI_MATCHED);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.FIELD_WORK);
    }

    @Test
    @DisplayName("✓3 WiFi 命中 + 出圈 = 通过, 无 FIELD_WORK, distanceM 记真实距离")
    void wifiMatchOutOfRangeNoFieldWork() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(new BigDecimal("32.100000"), new BigDecimal("119.400000"), "aa:bb:cc:dd:ee:ff"),
                point(), wifis(), ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
        assertThat(result.reasons()).contains(CheckinReasonEnum.WIFI_MATCHED);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.FIELD_WORK);
        assertThat(result.distanceM()).isGreaterThan(200);
    }

    @Test
    @DisplayName("✓4 MAC 大写横杠格式归一后命中小写冒号台账")
    void macFormatNormalized() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "AA-BB-CC-DD-EE-FF"), point(), wifis(),
                ctx(null, null, null), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.WIFI_MATCHED);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
    }

    @Test
    @DisplayName("✓5 WiFi 未命中 + 在点内 = 回落距离链通过, 无 WIFI_MATCHED")
    void wifiMismatchFallsBackToDistance() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(new BigDecimal("32.213621"), new BigDecimal("119.505296"), "11:22:33:44:55:66"),
                point(), wifis(), ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_PASS);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.WIFI_MATCHED);
    }

    @Test
    @DisplayName("✗1 WiFi 未命中 + 无定位 = LOCATION_INVALID 拒绝 (回落距离链)")
    void wifiMismatchNoLocationRejects() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "11:22:33:44:55:66"), point(), wifis(),
                ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_REJECT);
        assertThat(result.reasons()).contains(CheckinReasonEnum.LOCATION_INVALID);
    }

    @Test
    @DisplayName("✗2 占位 BSSID 02:00:00:00:00:00 视为未拿到 + 无定位 = 拒绝, 不命中")
    void wifiPlaceholderIgnored() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "02:00:00:00:00:00"), point(), wifis(),
                ctx(null, null, null), null);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_REJECT);
        assertThat(result.reasons()).contains(CheckinReasonEnum.LOCATION_INVALID);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.WIFI_MATCHED);
    }

    @Test
    @DisplayName("✗3 WiFi 命中 + 模拟定位 = 仍可疑 (防伪规则不豁免)")
    void wifiMatchEnvRiskStillSuspicious() {
        CheckinSignalInput signal = new CheckinSignalInput(1, new BigDecimal("32.213621"),
                new BigDecimal("119.505296"), new BigDecimal("20"), "gcj02", null, null, null,
                true, false, false, null, "dev-a", null, "aa:bb:cc:dd:ee:ff");
        CheckinJudgeResult result = engine().evaluate(signal, point(), wifis(),
                ctx(null, null, null), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.WIFI_MATCHED,
                CheckinReasonEnum.MOCK_LOCATION);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_SUSPICIOUS);
    }

    @Test
    @DisplayName("✗4 WiFi 命中 + 间隔不足 = TOO_FREQUENT 拒绝 (间隔闸不豁免)")
    void wifiMatchTooFrequentStillRejects() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "aa:bb:cc:dd:ee:ff"), point(), wifis(),
                ctx(null, null, NOW.minusSeconds(60)), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.TOO_FREQUENT);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_REJECT);
    }

    @Test
    @DisplayName("✗5 WiFi 未命中 + 出圈 = FIELD_WORK 留痕 (外勤必拍兜底由写服务钉)")
    void wifiMismatchOutOfRangeFieldWork() {
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(new BigDecimal("32.100000"), new BigDecimal("119.400000"), "11:22:33:44:55:66"),
                point(), wifis(), ctx(null, null, null), null);
        assertThat(result.reasons()).contains(CheckinReasonEnum.FIELD_WORK);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.WIFI_MATCHED);
    }

    @Test
    @DisplayName("边界: WiFi mac 命中但所属点已不在启用台账 (孤儿) = 回落距离链, 无定位拒绝")
    void wifiOrphanFallsBack() {
        List<AttendanceCheckinQuery.CardWifiRow> orphan =
                List.of(new AttendanceCheckinQuery.CardWifiRow(99L, "孤儿WiFi", "aa:bb:cc:dd:ee:ff"));
        CheckinJudgeResult result = engine().evaluate(
                wifiSignal(null, null, "aa:bb:cc:dd:ee:ff"), point(), orphan,
                ctx(null, null, null), null);
        assertThat(result.reasons()).doesNotContain(CheckinReasonEnum.WIFI_MATCHED);
        assertThat(result.result()).isEqualTo(CheckinConstants.RESULT_REJECT);
    }
}
package com.jc.oa.hros.checkin;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.dto.CheckinCardPointView;
import com.jc.oa.hros.checkin.dto.CheckinShiftView;
import com.jc.oa.hros.checkin.mapping.CheckinMapping;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 班次锚/点位视图纯函数单测 (V186 联动刀; 期2 包A 换窗口 record 入参):
 * 未挂组/锚缺/休息班/工作班四态钉住 App 圆钮状态机的数据契约不漂移;
 * 点位行钉经纬度 plain 词面与半径透传 (窗口 record 字段映射)。
 */
class CheckinMappingTest {

    @Test
    @DisplayName("未挂组 (窗口锚 null) = null, App 折自由打卡形态")
    void nullGroupFoldsNull() {
        assertThat(CheckinMapping.shiftView(null)).isNull();
    }

    @Test
    @DisplayName("挂组但班次锚缺 (排班制无排班行/固定制非工作日) = restDay 灰条")
    void missingShiftRestDay() {
        CheckinShiftView view = CheckinMapping.shiftView(new AttendanceCheckinQuery.ShiftAnchor(
                null, null, true, List.of(), null, null, null));
        assertThat(view).isNotNull();
        assertThat(view.restDay()).isTrue();
        assertThat(view.shiftName()).isNull();
        assertThat(view.stages()).isEmpty();
    }

    @Test
    @DisplayName("休息班 = restDay + 班名词面保留 (灰条显示班名)")
    void restShiftKeepsName() {
        CheckinShiftView view = CheckinMapping.shiftView(new AttendanceCheckinQuery.ShiftAnchor(
                "休息", 2, true, List.of(), null, null, null));
        assertThat(view.restDay()).isTrue();
        assertThat(view.shiftName()).isEqualTo("休息");
    }

    @Test
    @DisplayName("工作班 = 全量窗口下发 (单窗口/宽限/可打卡时段, App 状态机数据源)")
    void workShiftFullWindows() {
        CheckinShiftView view = CheckinMapping.shiftView(new AttendanceCheckinQuery.ShiftAnchor(
                "行政班", 1, false,
                List.of(new AttendanceCheckinQuery.StageWindow(1, "09:00", "18:00")),
                10, "04:00", "03:59"));
        assertThat(view.restDay()).isFalse();
        assertThat(view.shiftName()).isEqualTo("行政班");
        assertThat(view.shiftType()).isEqualTo(1);
        assertThat(view.stages()).hasSize(1);
        assertThat(view.stages().get(0).no()).isEqualTo(1);
        assertThat(view.stages().get(0).start()).isEqualTo("09:00");
        assertThat(view.stages().get(0).end()).isEqualTo("18:00");
        assertThat(view.graceMinutes()).isEqualTo(10);
        assertThat(view.cardStart()).isEqualTo("04:00");
        assertThat(view.cardEnd()).isEqualTo("03:59");
    }

    @Test
    @DisplayName("灰条形态卡段词面 = null 原样透传 (与实体分支空串词面的接口差异保真)")
    void restPlaceholderKeepsNullCardTimes() {
        CheckinShiftView view = CheckinMapping.shiftView(new AttendanceCheckinQuery.ShiftAnchor(
                null, null, true, List.of(), null, null, null));
        assertThat(view.restDay()).isTrue();
        assertThat(view.cardStart()).isNull();
        assertThat(view.cardEnd()).isNull();
        assertThat(view.graceMinutes()).isNull();
    }

    @Test
    @DisplayName("点位行字段映射: id/名称/地址/半径透传, 经纬度出 plain 词面")
    void cardPointRowMapsPlainCoords() {
        CheckinCardPointView view = CheckinMapping.cardPointView(
                new AttendanceCheckinQuery.CardPointRow(7L, "公司总部", "园区A座", 200,
                        new BigDecimal("119.505296"), new BigDecimal("32.213600")));
        assertThat(view.id()).isEqualTo(7L);
        assertThat(view.name()).isEqualTo("公司总部");
        assertThat(view.addressName()).isEqualTo("园区A座");
        assertThat(view.rangeM()).isEqualTo(200);
        assertThat(view.longitude()).isEqualTo("119.505296");
        assertThat(view.latitude()).isEqualTo("32.213600");
    }

    @Test
    @DisplayName("点位行空坐标 = 词面空串兜底, 空地址原样透传 (不抛 NPE, 接口语义不变)")
    void cardPointRowBlankCoordsFoldEmpty() {
        CheckinCardPointView view = CheckinMapping.cardPointView(
                new AttendanceCheckinQuery.CardPointRow(8L, "临时点", null, null, null, null));
        assertThat(view.addressName()).isNull();
        assertThat(view.longitude()).isEmpty();
        assertThat(view.latitude()).isEmpty();
        assertThat(view.rangeM()).isNull();
    }
}

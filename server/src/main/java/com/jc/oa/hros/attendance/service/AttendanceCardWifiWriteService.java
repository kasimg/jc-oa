package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.factory.AttendanceCalendarFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceCardWifiMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡 WiFi 写服务 (V144 刀1): 新增/编辑 + 删除。
 * ssid+mac 未删行内唯一 (ATT-1055, 编辑排除自身); 删除不校验流水引用 (台账语义同地点)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceCardWifiWriteService {

    private final AttendanceCardWifiMapper wifiMapper;
    private final AttendanceCalendarFactory calendarFactory;

    /** 新增/编辑合一: id 空 = 插入; ssid+mac 查重 (编辑排除自身) → 落库 → 回显行 */
    @Transactional
    public AttendanceCardWifiView save(AttendanceCardWifiSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceCardWifiEntity current = id == null ? null
                : AttendanceErrorCode.CARD_WIFI_NOT_FOUND.require(wifiMapper.selectById(id));
        AttendanceCardWifiEntity entity = calendarFactory.cardWifi(req);
        assertPairUnique(entity, current);
        if (current == null) {
            wifiMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            wifiMapper.updateById(entity);
        }
        return AttendanceMapping.cardWifiView(wifiMapper.selectById(entity.getId()));
    }

    /** 删除: 查无 ATT-1054; 逻辑删 */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceCardWifiEntity wifi = AttendanceErrorCode.CARD_WIFI_NOT_FOUND.require(
                wifiMapper.selectById(OrgIdUtils.parseOrNull(req.id())));
        wifiMapper.deleteById(wifi.getId());
    }

    /** ssid+mac 未删行内唯一, 编辑排除自身 (ATT-1055) */
    private void assertPairUnique(AttendanceCardWifiEntity entity, AttendanceCardWifiEntity self) {
        AttendanceCardWifiEntity hit = wifiMapper.selectOne(
                Wrappers.<AttendanceCardWifiEntity>lambdaQuery()
                        .eq(AttendanceCardWifiEntity::getSsid, entity.getSsid())
                        .eq(AttendanceCardWifiEntity::getMac, entity.getMac())
                        .ne(self != null, AttendanceCardWifiEntity::getId,
                                self == null ? null : self.getId())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.CARD_WIFI_DUPLICATE.of(entity.getSsid());
        }
    }
}

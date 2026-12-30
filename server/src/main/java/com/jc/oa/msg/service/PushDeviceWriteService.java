package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.entity.SysPushDeviceEntity;
import com.jc.oa.msg.mapper.PushDeviceMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 推送设备绑定写/读 (controller 薄, 分层闸): bind 幂等 upsert (同人同 CID 刷新平台串),
 * status 查本人设备。
 */
@Service
@RequiredArgsConstructor
public class PushDeviceWriteService {

    private final PushDeviceMapper devices;

    /** 绑定当前登录人的一台设备 (同人同 CID 幂等); userId 由 controller 从会话取入 */
    @Transactional
    public void bind(Long userId, String cid, String platform) {
        SysPushDeviceEntity row = devices.selectOne(Wrappers.<SysPushDeviceEntity>lambdaQuery()
                .eq(SysPushDeviceEntity::getUserId, userId)
                .eq(SysPushDeviceEntity::getCid, cid)
                .last(OaConstants.SQL_LIMIT_ONE));
        if (row == null) {
            row = new SysPushDeviceEntity();
            row.setUserId(userId);
            row.setCid(cid);
        }
        row.setPlatform(OaTexts.text(platform));
        if (row.getId() == null) {
            devices.insert(row);
        } else {
            devices.updateById(row);
        }
    }

    /** 本人绑定列表 (boundAt = 首绑时间) */
    @Transactional(readOnly = true)
    public List<SysPushDeviceEntity> listOf(Long userId) {
        return devices.selectList(Wrappers.<SysPushDeviceEntity>lambdaQuery()
                .eq(SysPushDeviceEntity::getUserId, userId)
                .orderByDesc(SysPushDeviceEntity::getId));
    }

    /** 解绑当前登录人的一台设备 (登出时调; 未绑定静默返回) */
    @Transactional
    public void unbind(Long userId, String cid) {
        devices.delete(Wrappers.<SysPushDeviceEntity>lambdaQuery()
                .eq(SysPushDeviceEntity::getUserId, userId)
                .eq(SysPushDeviceEntity::getCid, cid));
    }
}

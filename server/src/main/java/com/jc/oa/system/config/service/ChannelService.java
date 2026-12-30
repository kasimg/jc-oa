package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.dto.ChannelCreateRequest;
import com.jc.oa.system.config.dto.ChannelView;
import com.jc.oa.system.config.dto.ChannelsRowView;
import com.jc.oa.system.config.entity.SysChannelEntity;
import com.jc.oa.system.config.mapper.SysChannelMapper;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;

/**
 * 渠道服务 (系统配置-渠道管理; 契约 docs/api-contracts/system.md §1.2/§2)。
 * 站内消息一定会发, 故 type=内置 的行不可停用 (前端按钮 disabled, 后端二次拦)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChannelService {

    /** 渠道类型白名单 (字面量单源 {@link SystemConstants#CHANNEL_TYPES}) */
    static final Set<String> TYPES = SystemConstants.CHANNEL_TYPES;

    private static final String BUILTIN_TYPE = SystemConstants.CHANNEL_BUILTIN;

    private final SysChannelMapper channelMapper;

    public List<ChannelView> list() {
        return channelMapper.selectList(Wrappers.<SysChannelEntity>lambdaQuery().orderByAsc(SysChannelEntity::getId))
                .stream().map(this::toDto).toList();
    }

    /** 读端点用: 同一查询的行包直出 (B9a 两口一源; id 零消费死键砍除, 聚合侧 list() 全量在役至 B9b 不动) */
    public List<ChannelsRowView> rowViews() {
        return channelMapper.selectList(Wrappers.<SysChannelEntity>lambdaQuery().orderByAsc(SysChannelEntity::getId))
                .stream().map(r -> new ChannelsRowView(r.getName(), r.getType(), r.getNote(), r.getEnabled()))
                .toList();
    }

    /** 启停取反 (即时生效, 无二次确认) */
    @Transactional
    public ChannelView toggle(String name) {
        SysChannelEntity row = requireByName(name);
        boolean target = !Boolean.TRUE.equals(row.getEnabled());
        if (!target && BUILTIN_TYPE.equals(row.getType())) {
            throw SysConfigErrorCode.CHANNEL_BUILTIN_LOCKED.of();
        }
        row.setEnabled(target);
        channelMapper.updateById(row);
        log.info(SystemConstants.LOG_CHANNEL_TOGGLE, name, target);
        return toDto(row);
    }

    /** 新增渠道 (名称查重; 初始状态缺省停用) */
    @Transactional
    public ChannelView create(ChannelCreateRequest req) {
        String name = req.name() == null ? EMPTY : OaTexts.trim(req.name());
        if (name.isEmpty()) {
            throw SysConfigErrorCode.CHANNEL_NAME_REQUIRED.of();
        }
        if (req.type() == null || !TYPES.contains(req.type())) {
            throw SysConfigErrorCode.CHANNEL_TYPE_INVALID.of();
        }
        if (channelMapper.selectCount(Wrappers.<SysChannelEntity>lambdaQuery()
                .eq(SysChannelEntity::getName, name)) > 0) {
            throw SysConfigErrorCode.CHANNEL_NAME_EXISTS.of();
        }
        SysChannelEntity row = new SysChannelEntity();
        row.setName(name);
        row.setType(req.type());
        row.setNote(req.note() == null ? EMPTY : OaTexts.trim(req.note()));
        row.setEnabled(Boolean.TRUE.equals(req.enabled()));
        channelMapper.insert(row);
        return toDto(row);
    }

    /** 名称定位 (重名时取 id 最小行; sys_channel.name 无唯一约束, 缺口已记契约 §6) */
    private SysChannelEntity requireByName(String name) {
        List<SysChannelEntity> hits = channelMapper.selectList(Wrappers.<SysChannelEntity>lambdaQuery()
                .eq(SysChannelEntity::getName, name).orderByAsc(SysChannelEntity::getId));
        if (hits.isEmpty()) {
            throw SysConfigErrorCode.CHANNEL_NOT_FOUND.of();
        }
        return hits.get(0);
    }

    private ChannelView toDto(SysChannelEntity row) {
        return new ChannelView(row.getId(), row.getName(), row.getType(), row.getNote(),
                Boolean.TRUE.equals(row.getEnabled()));
    }
}

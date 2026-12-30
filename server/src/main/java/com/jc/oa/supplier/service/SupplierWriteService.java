package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.supplier.SupplierConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierInviteView;
import com.jc.oa.supplier.dto.SupplierRowView;
import com.jc.oa.supplier.dto.SupplierIdRequest;
import com.jc.oa.supplier.dto.SupplierInviteRequest;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupInviteEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupInviteMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.factory.SupplierFactory;
import com.jc.oa.common.base.OaTexts;
import java.nio.charset.StandardCharsets;

/**
 * 邀约流动作面 (契约 §2 /invite 与 /resend-invite, 及 /toggle):
 * 邀约 = 名称查重建档 (status=2 待供应商完善全空壳) + 发一次性 token (7 天, 链接不含口令);
 * 重发 = 旧有效 token 全部作废 (used_at=now) + 发新 token; 停启用 = 启用↔停用互切。
 */
@Service
@RequiredArgsConstructor
public class SupplierWriteService {

    private final SupSupplierMapper supplierMapper;
    private final SupInviteMapper inviteMapper;
    private final SupplierLogWriter logs;
    private final SupplierQueryService queryService;
    private final SupplierFactory factory;
    private final OaProps props;
    private final SupplierSelfWriteValidator selfWrite;
    private final SupplierDeleteValidator deleteValidator;

    /** 邀约建号: 查重 → 全空壳建档 → token → 留痕「创建 → 邀约建号(s00xx)」; data=邀约信息 */
    @Transactional
    public SupplierInviteView invite(SupplierInviteRequest req) {
        String name = req.name() == null ? EMPTY : OaTexts.trim(req.name());
        if (supplierMapper.selectCount(Wrappers.<SupSupplierEntity>lambdaQuery()
                .eq(SupSupplierEntity::getName, name)) > 0) {
            throw SupplierErrorCode.NAME_EXISTS.of();
        }
        SupSupplierEntity row = factory.shellSupplier(name);
        // : 名称预检只挡生效行, 逻辑删档占位 (表级 UNIQUE 不带 deleted) 由 guard 兜底回 SUP-0001
        SupplierUniqueGuard.guard(() -> supplierMapper.insert(row));
        SupInviteEntity invite = issueToken(row.getId());
        String account = SupplierMapping.account(row.getId());
        logs.change(row.getId(), SupplierConstants.LOG_CREATE, OaConstants.DASH, String.format(SupplierConstants.LOG_INVITE_TO_FMT, account));
        return new SupplierInviteView(SupplierMapping.code(row.getId()),
                props.portalOrigin() + SupplierConstants.PATH_INVITE + invite.getToken(), invite.getToken(),
                SupplierMapping.dateTime(invite.getExpiresAt()), account);
    }

    /** 重发邀请: 旧有效 token (used_at IS NULL) 全部作废 → 发新 token; 留痕「重发邀请」 */
    @Transactional
    public SupplierInviteView resend(SupplierIdRequest req) {
        SupSupplierEntity current = queryService.requireRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        List<SupInviteEntity> live = inviteMapper.selectList(Wrappers.<SupInviteEntity>lambdaQuery()
                .eq(SupInviteEntity::getSupplierId, current.getId())
                .isNull(SupInviteEntity::getUsedAt));
        for (SupInviteEntity old : live) {
            inviteMapper.updateById(factory.inviteUsedPatch(old));
        }
        SupInviteEntity invite = issueToken(current.getId());
        logs.change(current.getId(), SupplierConstants.LOG_REINVITE, OaConstants.DASH, SupplierConstants.LOG_REINVITE_TO);
        // 返回与 /invite 同款邀约对象 (前端 resendInvite 期望 {id,url,token,expiresAt,account})
        return new SupplierInviteView(SupplierMapping.code(current.getId()),
                props.portalOrigin() + SupplierConstants.PATH_INVITE + invite.getToken(), invite.getToken(),
                SupplierMapping.dateTime(invite.getExpiresAt()),
                SupplierMapping.account(current.getId()));
    }

    /** 加供应商主档行锁后再取 (停用/编辑保存/变更确认与门户成单串行化; 缺/编号非法 → SUP-0002) */
    public SupSupplierEntity lockRow(String code) {
        Long id = SupplierMapping.parseCode(code);
        return SupplierErrorCode.NOT_FOUND.require(id == null ? null : supplierMapper.selectOne(
                Wrappers.<SupSupplierEntity>lambdaQuery()
                        .eq(SupSupplierEntity::getId, id)
                        .last(OaConstants.SQL_FOR_UPDATE)));
    }

    /** 停启用互切 (契约 §2): 启用↔停用; 待供应商完善拒绝 SUP-0005; 留痕「状态 from→to」 */
    @Transactional
    public SupplierRowView toggle(SupplierIdRequest req) {
        SupSupplierEntity current = lockRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        if (Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_PENDING).equals(current.getStatus())) {
            throw SupplierErrorCode.PENDING_NOT_DISABLE.of();
        }
        int from = current.getStatus() == null
                ? SupplierConstants.ARCHIVE_STATUS_ENABLED : current.getStatus();
        int to = from == SupplierConstants.ARCHIVE_STATUS_ENABLED
                ? SupplierConstants.ARCHIVE_STATUS_DISABLED : SupplierConstants.ARCHIVE_STATUS_ENABLED;
        if (to == SupplierConstants.ARCHIVE_STATUS_DISABLED) {
            deleteValidator.assertCanDisable(current.getId());
        }
        supplierMapper.update(null, new LambdaUpdateWrapper<SupSupplierEntity>()
                .eq(SupSupplierEntity::getId, current.getId())
                .set(SupSupplierEntity::getStatus, to)
                .set(SupSupplierEntity::getUpdatedAt, OaTime.now()));
        logs.change(current.getId(), SupplierConstants.LABEL_STATUS, SupplierMapping.stateText(from),
                SupplierMapping.stateText(to));
        return queryService.rowOf(current.getId());
    }

    /** 发 token (供门户激活复用): 32 位 hex, 7 天有效 (行构造在 SupplierFactory) */
    @Transactional
    public SupInviteEntity issueToken(long supplierId) {
        SupInviteEntity invite = factory.newInvite(supplierId);
        inviteMapper.insert(invite);
        return invite;
    }

    /**
     * 保存草稿 (丙4): 全量草稿 payload 原样序列化进 draft_payload, <b>跳过全部校验</b>
     * (格式闸/必填层都不挂 —— 草稿就是要让没填完的东西也有处落); 只写本列不碰主档与 status。
     * 归属闸不在「全部校验」之列: 供应商会话只能存自己的档 (取行之前判, B6b 收尾从严刀)。
     * 序列化后超 DRAFT_MAX_BYTES 拒 SUP-0019 (量的是存储体量, 与 HTTP 报文口径天然一致)。
     */
    @Transactional
    public SupplierRowView saveDraft(SupplierProfileRequest req) {
        selfWrite.checkOwnArchive(req.id());
        SupSupplierEntity current = queryService.requireRow(req.id());
        deleteValidator.assertNotPendingDelete(current.getId());
        String json = SupplierMapping.toJson(req);
        if (json.getBytes(StandardCharsets.UTF_8).length > SupplierConstants.DRAFT_MAX_BYTES) {
            throw SupplierErrorCode.DRAFT_TOO_LARGE.of();
        }
        supplierMapper.update(null, new LambdaUpdateWrapper<SupSupplierEntity>()
                .eq(SupSupplierEntity::getId, current.getId())
                .set(SupSupplierEntity::getDraftPayload, json)
                .set(SupSupplierEntity::getUpdatedAt, OaTime.now()));
        return queryService.rowOf(current.getId());
    }
}

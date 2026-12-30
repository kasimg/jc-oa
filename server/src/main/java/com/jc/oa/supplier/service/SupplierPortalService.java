package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.SupplierScopeSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.SupplierPortalProps;
import com.jc.oa.supplier.dto.PortalActivateRequest;
import com.jc.oa.supplier.dto.PortalActivateView;
import com.jc.oa.supplier.dto.PortalDraftView;
import com.jc.oa.supplier.dto.PortalInviteInfoView;
import com.jc.oa.supplier.dto.PortalLoginView;
import com.jc.oa.supplier.dto.PortalLoginRequest;
import com.jc.oa.supplier.entity.SupInviteEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupInviteMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import com.jc.oa.system.sysadmin.service.SysPortalAccountWriteService;
import com.jc.oa.system.sysadmin.service.SysPortalAccountWriteService.PortalAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.factory.SupplierFactory;
import com.jc.oa.common.base.OaTexts;

/**
 * 供应商门户端点 (契约 §2, 范围裁定随本域): invite-info 落地页三态探测 /
 * activate 自设密码开号 (2026-10-16 BP2 B 案: 不建单不通知, 契约 §5-B) / login 会话登录 /
 * draft 本档草稿读口 (B6b 2026-11-07: 换设备找回草稿, 档案按会话 sid 定, 不收前端 id)。
 * 门户账号 = sys_user.username = s00xx (与手机号解绑, user_type=1 供应商)。
 * 登录失败分两段 (B6b 2026-11-07): 错密码 / 账号不存在统一 SUP-0008 (防账号枚举); 密码验对后
 * 停用 / 审核中按子状态专门提示 SUP-0021/0022 ({@link SupplierLoginValidator};
 * 2026-11-12 起待完善无待审单放行续填, 曾用的 SUP-0020 退役)。
 * 防爆破 = sys_user.pwd_wrong_count DB 计数, 连续失败 5 次锁 10min (E6, 不引 Redis);
 * 只计错密码 —— 密码验对即清零 (未启用档不计入, 旧错次不残留)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierPortalService {

    private final SupSupplierMapper supplierMapper;
    private final SupInviteMapper inviteMapper;
    private final SysPortalAccountWriteService portalAccounts;
    private final SecuritySessionService sessionService;
    private final SupplierWriteService writeService;
    private final SupplierFactory factory;
    private final SupplierQueryService queryService;
    private final SupplierPortalProps portalProps;
    private final SupplierLoginValidator loginValidator;
    private final SupplierScopeSource scopeSource;

    /** GET invite-info: {supplierName, account, state: valid|used|expired, activated}; 不吐密码。
     *  activated 判定 = sys_user 已有该 s00xx 行 (激活 upsert 与管理员建号/重置都落此表, 有行即密码已设):
     *  已激活账号收到的链接语义实为重置密码, 落地页文案跟随 (B0-①)。 */
    public PortalInviteInfoView inviteInfo(String token) {
        SupInviteEntity invite = inviteMapper.selectOne(Wrappers.<SupInviteEntity>lambdaQuery()
                .eq(SupInviteEntity::getToken, token == null ? EMPTY : OaTexts.trim(token)));
        String state = SupplierConstants.INVITE_EXPIRED;
        String supplierName = EMPTY;
        String account = EMPTY;
        boolean activated = false;
        if (invite != null) {
            if (invite.getUsedAt() != null) {
                state = SupplierConstants.INVITE_USED;
            } else if (invite.getExpiresAt() != null
                    && invite.getExpiresAt().isAfter(OaTime.now())) {
                state = SupplierConstants.INVITE_VALID;
            }
            SupSupplierEntity supplier = supplierMapper.selectById(invite.getSupplierId());
            if (supplier != null) {
                supplierName = supplier.getName();
                account = SupplierMapping.account(supplier.getId());
                activated = portalAccounts.exists(account);
            }
        }
        return new PortalInviteInfoView(supplierName, account, state, activated);
    }

    /**
     * 激活: token 三态校验 (SUP-0003) → 建 s00xx 账号 (BCrypt) → token 用讫 → 激活即建会话。
     * 2026-10-16 BP2 B 案: 激活不再建任何单 (旧版此处建空 fields 的初始完善 change_req 并通知商务,
     * 商务侧只见「0 个字段变更」的空壳单, 确认它等于把没资料的壳档置启用)。开闸行
     * (待供应商完善→启用) 由资料页首填 /change-submit 承载 —— 壳档 diff 恒含该状态行,
     * 商务确认首填单即「资料生效+置启用」一次完成 (SupplierChangeService.applyPayload);
     * 激活通知随之取消 = 有意取舍, 商务从列表页待完善状态可见这家, 行动闸 = 首填单确认。
     * 激活即建立后端会话 (与 login 同构): 前端两段式「自设密码→资料页首填」激活后直接进门户。
     * 2026-11-12 起 login 对待完善无待审单档同样放行 (激活会话断线后可密码重登续填);
     * 已提交待审核仍挡在 login 之外 (SUP-0021), 会话断线找商务确认后再登。
     */
    @Transactional
    public PortalActivateView activate(PortalActivateRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        SupInviteEntity invite = requireValidToken(req.token());
        SupSupplierEntity supplier = queryService.requireRow(invite.getSupplierId());
        PortalAccount user = portalAccounts.upsertSupplierAccount(
                SupplierMapping.account(supplier.getId()), supplier.getName(), req.password());
        inviteMapper.updateById(factory.inviteUsedPatch(invite));
        sessionService.establish(request, response, new LoginPrincipal(
                user.id(), user.username(), user.nickname(),
                Boolean.TRUE.equals(user.mustChangePassword())));
        return new PortalActivateView(supplier.getName(),
                SupplierMapping.account(supplier.getId()));
    }

    /** 门户登录: s00xx + BCrypt → 会话 Cookie。错密码 / 账号不存在 / 非门户账号 → SUP-0008 (前两者计失败次数);
     *  密码验对 → 先清失败计数, 再过状态闸 (停用 SUP-0022 / 审核中 SUP-0021, 待完善无单放行续填) */
    public PortalLoginView login(PortalLoginRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        String account = req.account() == null ? EMPTY : OaTexts.trim(req.account());
        PortalAccount user = portalAccounts.find(account);
        if (user != null && isLocked(user)) {
            throw SupplierErrorCode.LOGIN_LOCKED.of();
        }
        if (user == null || !portalAccounts.passwordMatches(user.id(), req.password())) {
            registerFailure(user);
            throw SupplierErrorCode.LOGIN_FAILED.of();
        }
        Long supplierId = SupplierMapping.parseAccount(account);
        // 非门户账号 (s00xx 解析不出) / 档案已删: 与错密码同码同文, 不给枚举者状态信号, 也不动非门户账号的计数
        SupSupplierEntity supplier = SupplierErrorCode.LOGIN_FAILED.require(
                supplierId == null ? null : supplierMapper.selectById(supplierId));
        // 密码已验对 = 身份已证: 计数先清零再判状态 —— 未启用档这一次不计入, 此前的错次也不残留
        // (B6b 前不清零: 错 4 次 → 对 1 次被拒 → 再错 1 次即锁 10 分钟)
        portalAccounts.clearLoginFailure(user.id());
        loginValidator.checkLoginState(supplier, user.id());
        boolean mustChange = Boolean.TRUE.equals(user.mustChangePassword());
        sessionService.establish(request, response, new LoginPrincipal(
                user.id(), user.username(), user.nickname(), mustChange));
        return new PortalLoginView(user.username(), user.nickname(),
                SupplierMapping.code(supplier.getId()), mustChange);
    }

    /** GET draft: 本档草稿 (B6b)。档案只认会话 sid (SupplierScopeSource 两级反查), 请求参数一概不收 ——
     *  别家会话带谁的编号来都只读到自己的; 非供应商会话 / 档案查无 / 无草稿 → draft=null 空壳不报错 */
    public PortalDraftView draft() {
        String sid = scopeSource.sidCodeOf(ActorUtils.idOrNull());
        Long id = SupplierMapping.parseCode(sid);
        SupSupplierEntity supplier = id == null ? null : supplierMapper.selectById(id);
        return new PortalDraftView(sid,
                supplier == null ? null : SupplierMapping.toProfile(supplier.getDraftPayload()));
    }

    // ---------------------------------------------------------------- 内部

    /** 锁定判定: locked_until 在未来 (到期自愈, 无需定时任务) */
    private boolean isLocked(PortalAccount user) {
        return user.lockedUntil() != null && user.lockedUntil().isAfter(OaTime.now());
    }

    /** 失败计数落库: 账号不存在不计数 (无行可计, 也不给枚举者「账号存在」的信号);
     */
    private void registerFailure(PortalAccount user) {
        if (user == null) {
            return;
        }
        int wrong = user.pwdWrongCount() == null ? 1 : user.pwdWrongCount() + 1;
        boolean lock = wrong >= portalProps.maxWrongCount();
        if (lock) {
            log.warn(SupplierConstants.WARN_PORTAL_LOCKED, portalProps.maxWrongCount(),
                    portalProps.lockMinutes(), user.id());
        }
        portalAccounts.recordLoginFailure(user.id(), lock ? 0 : wrong,
                lock ? OaTime.now().plusMinutes(portalProps.lockMinutes()) : null);
    }

    /** token 三态: 不存在/已用/过期 → SUP-0003 (契约 §2 逐字) */
    private SupInviteEntity requireValidToken(String token) {
        SupInviteEntity invite = inviteMapper.selectOne(Wrappers.<SupInviteEntity>lambdaQuery()
                .eq(SupInviteEntity::getToken, token == null ? EMPTY : OaTexts.trim(token)));
        if (invite == null || invite.getUsedAt() != null || invite.getExpiresAt() == null
                || !invite.getExpiresAt().isAfter(OaTime.now())) {
            throw SupplierErrorCode.TOKEN_INVALID.of();
        }
        return invite;
    }
}

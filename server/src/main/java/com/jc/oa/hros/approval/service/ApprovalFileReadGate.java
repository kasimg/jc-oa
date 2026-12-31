package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileBizReadGate;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.file.FileUploadOwnerMapper;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批附件行级读闸 (ADR 0023 ticket 03): 实现 common SPI {@link FileBizReadGate},
 * 接管 approval/... 的 download/preview (两端口同闸)。
 *
 * <p>判定序: ① 供应商门户会话恒拒; ② 管理员基线放行（经查证审批域无独立全域查看权限点，
 * 仅保留写侧点 approval.flowdef.edit/form.backfill/handover.edit，全域可见口径与
 * {@link ApprovalAdminValidator} / {@link ApprovalQueryService} 一致，均为 admin 基线）;
 * ③ 已落单附件匹配 hros_approval_form JSONB {@code attachments}, 仅申请人/审批链节点处理人/抄送人放行,
 * 无关内部员工拒 (不回查上传归属表); ④ 未落单草稿态回查 {@code sys_file_upload_owner},
 * 仅上传人本人放行; 其余一律 fail-closed 拒绝。</p>
 */
@Component
@RequiredArgsConstructor
public class ApprovalFileReadGate implements FileBizReadGate {

    private static final String KEY_PATH = "path";

    private final PointGate pointGate;
    private final RoleViewSource roleViews;
    private final ApprovalFormMapper formMapper;
    private final ApprovalStepMapper stepMapper;
    private final FileUploadOwnerMapper ownerMapper;

    @Override
    public String biz() {
        return FileConstants.BIZ_APPROVAL;
    }

    @Override
    public boolean allows(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        RoleView role = roleViews.current();
        if ((role != null && role.supplierSession()) || pointGate.supplierSession()) {
            return false;
        }
        if (role != null && PermissionConstants.ADMIN.equals(role.base())) {
            return true;
        }
        Long me = ActorUtils.idOrNull();
        if (me == null) {
            return false;
        }
        String probe = OaJsonb.write(List.of(Map.of(KEY_PATH, path)));
        List<ApprovalFormEntity> forms = formMapper.selectByAttachmentPath(probe);
        if (!forms.isEmpty()) {
            return isRelatedToAny(forms, me);
        }
        return me.equals(ownerMapper.findUploaderId(path));
    }

    private boolean isRelatedToAny(List<ApprovalFormEntity> forms, Long me) {
        for (ApprovalFormEntity form : forms) {
            if (me.equals(form.getApplicantUserId()) || containsUserId(form.getCcUserIds(), me)) {
                return true;
            }
        }
        List<Long> formIds = forms.stream().map(ApprovalFormEntity::getId).toList();
        return stepMapper.countParticipantInForms(formIds, me) > 0;
    }

    private static boolean containsUserId(String ccJson, Long targetUserId) {
        for (String raw : OaJsonb.readStrList(OaTexts.text(ccJson))) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (targetUserId.equals(id)) {
                return true;
            }
        }
        return false;
    }
}

package com.jc.oa.hros.recruitment.service;

import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolAddRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolUpdateRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentTalentpoolEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.factory.RecruitmentFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentTalentpoolMapper;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人才库写服务: 入池、池内标签/备注整新、出池 (软删)。
 * 联动口径〔自研定案, 原站 candidate_record2talent 等端点未取证 recruitment.md §2.5/§3.6〕:
 * ① 入池只许终局档 32 初筛淘汰 / 43 未录 / 54 放弃 (REC-1081) —— 53 已入职转员工口径不归池,
 *   非终局档 (30/31/40/50) 显式拒; 候选人查无 REC-1010;
 * ② 一人一池位 (未删行内唯一, REC-1082 + partial unique 兜底); 出池 = 软删本行, 可再入;
 * ③ update 为标签/备注全量覆盖 (不换候选人挂靠, 池位 = 沉淀位, 换人须出池重入);
 * ④ 「转候选人重新跟进」不做 —— 漏斗不可逆纪律 (REC-1022) 下重新跟进无落点, 后置登记;
 *   人才激活 / 文件夹树 / 简历导入 / 批量关联职位一律不做。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentTalentpoolWriteService {

    /** 许可入池档位 (终局除已入职〔自研定案〕) */
    private static final Set<RecruitmentStageEnum> POOLABLE_STAGES =
            EnumSet.of(RecruitmentStageEnum.SCREEN_REJECTED, RecruitmentStageEnum.INTERVIEW_REJECTED,
                    RecruitmentStageEnum.GIVEN_UP);

    private final RecruitmentTalentpoolMapper poolMapper;
    private final RecruitmentTalentpoolQueryService poolQueryService;
    private final RecruitmentQueryService queryService;
    private final RecruitmentFactory factory;

    /** 入池: 档位闸 + 查重闸 → 造行落库; 回显池位行 */
    @Transactional
    public RecruitmentTalentpoolView add(RecruitmentTalentpoolAddRequest req) {
        Long candidateId = factory.requireId(req.candidateId());
        assertStageAllowsPool(candidateId);
        assertNotInPool(candidateId);
        RecruitmentTalentpoolEntity entity = factory.talentpool(candidateId, req.tags(), req.remark());
        poolMapper.insert(entity);
        return poolQueryService.poolDetail(entity.getId()).pool();
    }

    /** 池内整新: 标签/备注全量覆盖 (入池档位不回查 —— 沉淀位不因人后续状态语义变化而失效〔自研定案〕); 回显池位行 */
    @Transactional
    public RecruitmentTalentpoolView update(RecruitmentTalentpoolUpdateRequest req) {
        RecruitmentTalentpoolEntity current = RecruitmentErrorCode.TALENTPOOL_NOT_FOUND.require(
                poolQueryService.findPoolOrNull(OrgIdUtils.parseOrNull(req.id())));
        RecruitmentTalentpoolEntity entity =
                factory.talentpool(current.getCandidateId(), req.tags(), req.remark());
        entity.setId(current.getId());
        poolMapper.updateById(entity);
        return poolQueryService.poolDetail(current.getId()).pool();
    }

    /** 出池: 软删池位行 (查无/非数字 REC-1080; 候选人档案与轨迹原样保留, 可再入) */
    @Transactional
    public void remove(RecruitmentIdRequest req) {
        RecruitmentTalentpoolEntity pool = RecruitmentErrorCode.TALENTPOOL_NOT_FOUND.require(
                poolQueryService.findPoolOrNull(OrgIdUtils.parseOrNull(req.id())));
        poolMapper.deleteById(pool.getId());
    }

    /** 入池档位闸: 候选人存在未删 (REC-1010) 且处于 32/43/54 (其余 REC-1081) */
    private void assertStageAllowsPool(Long candidateId) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND
                .require(queryService.findCandidateOrNull(candidateId));
        RecruitmentStageEnum stage = RecruitmentStageEnum.ofCode(candidate.getStatus());
        if (stage == null || !POOLABLE_STAGES.contains(stage)) {
            throw RecruitmentErrorCode.TALENTPOOL_STAGE_NOT_ALLOWED.of(
                    RecruitmentStageEnum.textOf(candidate.getStatus()));
        }
    }

    /** 一人一池位查重 (REC-1082; partial unique 兜底) */
    private void assertNotInPool(Long candidateId) {
        if (poolQueryService.findPoolByCandidateOrNull(candidateId) != null) {
            throw RecruitmentErrorCode.TALENTPOOL_DUPLICATE.of();
        }
    }
}

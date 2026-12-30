package com.jc.oa.fin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.dto.AcctReadView.ExpMapLine;
import com.jc.oa.fin.dto.AcctReadView.SubjectLine;
import com.jc.oa.fin.dto.AcctReadView.SubjectsResponse;
import com.jc.oa.fin.entity.AcctMapEntity;
import com.jc.oa.fin.entity.AcctSubjectEntity;
import com.jc.oa.fin.mapper.AcctMapMapper;
import com.jc.oa.fin.mapper.AcctSubjectMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.fin.mapping.FinMapping;

/**
 * 会计科目读服务 —— GET /api/acct/subjects 的唯一生产者, 只读域无写端点。
 *
 * <p>leaf 在这里按编码树推导 (判据照前端 {@code acctLeafCodes} / SRC AcctPolicy.deriveLeaf:
 * 没有以「本编码.」开头的下级即明细, 带辅助核算不等于有下级); 行序 = id ASC, 与 V35 种子
 * 插入序一致 (前端「表序就是种子序」的钉两轨同序)。映射行的 warn 由前端种子快照合并,
 * 本服务不出该键 (V35 未落列, 见 AcctMapEntity 头注)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AcctQueryService {

    private final AcctSubjectMapper subjectMapper;
    private final AcctMapMapper mapMapper;

    public SubjectsResponse subjectsResponse() {
        List<AcctSubjectEntity> rows = subjectMapper.selectList(
                Wrappers.<AcctSubjectEntity>lambdaQuery().orderByAsc(AcctSubjectEntity::getId));
        Set<String> parents = new HashSet<>();
        for (AcctSubjectEntity r : rows) {
            String code = r.getCode();
            int dot = code.lastIndexOf('.');
            if (dot > 0) {
                parents.add(code.substring(0, dot));
            }
        }
        List<SubjectLine> subjects = rows.stream()
                .map(r -> FinMapping.subjectLine(r, !parents.contains(r.getCode())))
                .toList();
        List<ExpMapLine> expMaps = mapMapper.selectList(
                        Wrappers.<AcctMapEntity>lambdaQuery().orderByAsc(AcctMapEntity::getId))
                .stream()
                .map(FinMapping::expMapLine)
                .toList();
        return new SubjectsResponse(subjects, expMaps);
    }
}

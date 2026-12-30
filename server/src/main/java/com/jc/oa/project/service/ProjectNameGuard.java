package com.jc.oa.project.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目名双闸 (2026-10-29 起 checkstyle 300 行上限倒逼自 {@link ProjectWriteService} 拆出):
 * 同客户撞名 (UI4, PRJ-0022) + 项目名泄露客户信息 (BR-PRO-9 升级, PRJ-0036), 挂 create/update
 * 一口。泄露闸历史口径是三端「警告不阻断」(web/app 行内红字 + V10 列注释), 本刀升为服务端硬闸
 * —— 后端是绕过 UI 的兜底闸 (CUS-0012 同款手法), 别名剥离式与前端 projNameWarn
 * (web data/projects.ts / app biz/validators.ts) 同式, 两边不同源就会出现「前端放行、后端笼统拒」。
 */
@Component
@RequiredArgsConstructor
public class ProjectNameGuard {

    private final PrjProjectMapper projectMapper;
    private final PrjCustomerRefMapper customerRefs;

    /**
     * 双闸一口: 撞名 + 泄露。storedName 仅 update 传 (create 传 null) ——
     * 名字一字未改跳泄露闸, 存量脏项目改别字段不卡死 (前端 ProjEditDrawer / app projNameIssue
     * 同口径); 撞名闸恒查 (原名保存按主键排除自己, 天然放行)。
     */
    public void assertSavable(String name, Long customerId, Long selfId, String storedName) {
        requireNameFree(name, customerId, selfId);
        if (storedName == null || !OaTexts.trim(name).equals(OaTexts.text(storedName))) {
            assertClean(name);
        }
    }

    /**
     * 同客户撞名拦截 (UI4, oa-src d31c5b6 翻案「整名手输、同客户撞名拦下让人改名」):
     * 同 customer_id 下整名相等即拦, 报既有项目编号让人改名 (PRJ-0022)。口径留痕:
     * ① @TableLogic 令查重天然只看 live 行, 软删行不占名 (业务语义=同名项目不可并存);
     * ② 悬空档 (customer_id NULL) 互为同组参与查重; ③ update 按主键排除自己, 原名保存恒放行。
     * 库层兜底 uk_prj_project_customer_name (V224, live 行部分唯一索引) 与本闸同判据 ——
     * 2026-11-07 拍板推翻本类旧「不补唯一索引」决定: 服务端已把它当硬规则拦, 数据库跟上
     * 是让两层一致, 并发窗撞唯一由 DupKeyGuard 折 PRJ-0022 同句 (DUP_UKS)。
     */
    private void requireNameFree(String name, Long customerId, Long selfId) {
        List<PrjProjectEntity> hits = projectMapper.selectList(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(customerId != null, PrjProjectEntity::getCustomerId, customerId)
                .isNull(customerId == null, PrjProjectEntity::getCustomerId)
                .eq(PrjProjectEntity::getName, name)
                .ne(selfId != null, PrjProjectEntity::getId, selfId));
        if (!hits.isEmpty()) {
            throw ProjectErrorCode.NAME_DUP.of(name, hits.get(0).getCode());
        }
    }

    /** 名字撞任一客户别名即抛 PRJ-0036 ({} = 命中客户显示名集 / 建议代号), 干净放行 */
    private void assertClean(String name) {
        String n = OaTexts.trim(name);
        if (n.isEmpty()) {
            return;
        }
        List<PrjCustomerRefMapper.CustomerNameRef> hits = customerRefs.customerNames().stream()
                .filter(c -> aliases(c.name(), c.shortName()).stream().anyMatch(n::contains))
                .toList();
        if (hits.isEmpty()) {
            return;
        }
        String labels = hits.stream()
                .map(c -> OaTexts.hasText(c.shortName()) ? c.shortName() : c.name())
                .collect(Collectors.joining(ProjectConstants.SEP_DUNHAO));
        String code = hits.get(0).code();
        throw ProjectErrorCode.NAME_LEAK.of(labels,
                OaTexts.hasText(code) ? code : ProjectConstants.NAME_LEAK_CODE_HINT);
    }

    /** 客户别名集 (前端 custAliases 同式): 全称/简称原样 + 剥城市前缀与通用词后的核心词 (≥2 字才比) */
    private static List<String> aliases(String name, String shortName) {
        Set<String> out = new LinkedHashSet<>();
        for (String n : List.of(OaTexts.text(name), OaTexts.text(shortName))) {
            if (n.isEmpty()) {
                continue;
            }
            out.add(n);
            String core = OaTexts.trim(n.replaceFirst(ProjectConstants.RE_CITY_PREFIX, EMPTY)
                    .replaceAll(ProjectConstants.RE_GENERIC_WORDS, EMPTY));
            if (core.length() >= 2) {
                out.add(core);
            }
        }
        return out.stream().filter(x -> x.length() >= 2).toList();
    }
}

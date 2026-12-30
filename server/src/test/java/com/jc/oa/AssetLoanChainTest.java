package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.asset.mapping.AssetMapping;
import com.jc.oa.asset.mapper.AssetLogMapper;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AB3 租借在外集成测试 (契约 asset.md §6) —— 在借口径全支路: 领用带 due_on = 在借
 * (due_on/领用人随行), 再归还清, 送修/修复不清 (修着也欠着), 调拨换人带新日期覆盖,
 * 调拨不带日期 = 长期配发清, 归还后送修不复活在借。2026-10-20 手工流转收口: /api/asset/flow
 * 退役, 在借链改走 asset_log 直插造 (真轨在借行的生产写入口 = 资产租借审批回写
 * AssetApprovalWriteBackNotifier, V168 起; 集成形状钉在 AssetApprovalWriteBackFlowTest);
 * 在借判定一律走
 * {@link AssetMapping#loanOf} (前端 assetLoan 同判据), 并钉 bootstrap assetLogs 行 dueOn 键
 * (AB3 追加键, 前端缺键兜空串零感知)。基线资产 = V35 种子 01-04-2026-00001 (零日志闲置)。
 */
public class AssetLoanChainTest extends AssetTestSupport {

    private static final String CODE = "01-04-2026-00001";

    @Autowired
    AssetLogMapper logMapper;

    /** 流转日志一行直插 (dueOn null = 长期配发; kind: 1领用 2归还 3调拨 4送修 5修复) */
    private void log(int kind, String who, String dueOn) {
        jdbc.update("""
                insert into asset_log (asset_code, kind, who, note, operator_name, due_on, created_at)
                values (?, ?, ?, NULL, '孙黎', ?::date, TIMESTAMPTZ '2026-10-10 00:00:00')
                """, CODE, kind, who, dueOn);
    }

    /** 在借现算 (读侧单源): 该资产全部日志按 id ASC 喂 loanOf */
    private AssetLogEntity loan() {
        return AssetMapping.loanOf(logMapper.selectList(Wrappers.<AssetLogEntity>lambdaQuery()
                .eq(AssetLogEntity::getAssetCode, CODE).orderByAsc(AssetLogEntity::getId)));
    }

    @Test
    void issueWithDueOnIsOnLoanAndReturnClearsIt() {
        loadV35();
        log(1, "张三", "2026-11-15");
        AssetLogEntity loan = loan();
        assertThat(loan).isNotNull();
        assertThat(loan.getDueOn()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(loan.getWho()).isEqualTo("张三");
        // bootstrap 行形状: assetLogs.dueOn 键出日期段
        assertThat(rows("assetLogs").stream().filter(r -> CODE.equals(r.get("assetId")))
                .filter(r -> "领用".equals(r.get("kind"))).findFirst().orElseThrow())
                .containsEntry("dueOn", "2026-11-15");
        // 再归还 → 清
        log(2, null, null);
        assertThat(loan()).isNull();
    }

    @Test
    void repairAndFixDoNotClearLoan() {
        loadV35();
        log(1, "张三", "2026-11-15");
        // 送修 → 修复: 修着也欠着, 在借行原样 (due_on 不变)
        log(4, null, null);
        log(5, null, null);
        assertThat(loan().getDueOn()).isEqualTo(LocalDate.of(2026, 11, 15));
    }

    @Test
    void transferOverwritesDueOnAndHolder() {
        loadV35();
        log(1, "张三", "2026-11-15");
        // 调拨换人带新日期: 在借行切到调拨行 (who/due_on 都换)
        log(3, "李四", "2026-12-01");
        AssetLogEntity loan = loan();
        assertThat(loan.getDueOn()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(loan.getWho()).isEqualTo("李四");
    }

    @Test
    void transferWithoutDueOnIsLongTermIssue() {
        loadV35();
        log(1, "张三", "2026-11-15");
        // 调拨不带日期 = 长期配发, 清在借
        log(3, "李四", null);
        assertThat(loan()).isNull();
    }

    @Test
    void returnThenRepairDoesNotReviveLoan() {
        loadV35();
        log(1, "张三", "2026-11-15");
        log(2, null, null);
        // 归还后送修: 不复活在借
        log(4, null, null);
        assertThat(loan()).isNull();
    }
}

package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.contract.enums.ContractWorkStatusEnum;
import com.jc.oa.hros.contract.enums.ContractWorkTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 合同未签列表词面逐字钉 (2026-11-07 从严刀期3包G): contract 域私有词面枚举
 * (ContractWorkStatusEnum/ContractWorkTypeEnum) 是人事域枚举的值域照抄件
 * (冻结回头边 contract→personnel 已删, 主代码不许再 import),
 * 两个 textOf 映射必须与人事域枚举输出逐字一致 —— personnel 改词表时本测试红,
 * 提醒同步 contract 词面 (测试对照 import 人事枚举不受闸限制)。
 */
class ContractNotSignedVocabularyTest {

    /** 全值域对照 (含 DB CHECK 外码与 null 的兜空串行为) */
    @Test
    void work_status_text_matches_personnel_enum_verbatim() {
        for (Integer code : Arrays.asList(-3, -2, -1, 0, 1, 2, 3, 4, 5, null)) {
            assertThat(ContractWorkStatusEnum.textOf(code))
                    .as("workStatus %s 词面须与人事域 WorkStatusEnum 逐字一致", code)
                    .isEqualTo(WorkStatusEnum.textOf(code));
        }
        assertThat(ContractWorkStatusEnum.textOf(2)).isEqualTo("正式");
        assertThat(WorkStatusEnum.textOf(1)).isEqualTo("试用");
    }

    /** 全值域对照 (含 DB CHECK 外码与 null 的兜空串行为) */
    @Test
    void work_type_text_matches_personnel_enum_verbatim() {
        for (Integer code : Arrays.asList(-1, 0, 1, 2, 3, 4, 5, null)) {
            assertThat(ContractWorkTypeEnum.textOf(code))
                    .as("workType %s 词面须与人事域 WorkTypeEnum 逐字一致", code)
                    .isEqualTo(WorkTypeEnum.textOf(code));
        }
        assertThat(ContractWorkTypeEnum.textOf(0)).isEqualTo("全职");
    }

    /** 未签列表两列文案联合取样 (ContractActionFlowTest 钉 workStatusText=正式 的同源口径) */
    @Test
    void not_signed_row_pair_sample_stays_verbatim() {
        List<Integer> statusCodes = Arrays.asList(-2, -1, 1, 2, 3, 4);
        List<Integer> typeCodes = Arrays.asList(0, 1, 2, 3, 4);
        for (Integer s : statusCodes) {
            for (Integer t : typeCodes) {
                assertThat(ContractWorkStatusEnum.textOf(s) + "/" + ContractWorkTypeEnum.textOf(t))
                        .isEqualTo(WorkStatusEnum.textOf(s) + "/" + WorkTypeEnum.textOf(t));
            }
        }
    }
}

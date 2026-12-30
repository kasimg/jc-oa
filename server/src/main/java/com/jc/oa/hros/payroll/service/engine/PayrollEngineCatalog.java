package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Input;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine.Result;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 计算引擎注册表 + 能力位统一裁剪 (照 ApprovalWritebackNotifier 分发器先例): Spring 集合注入全部实现,
 * 构造期按能力表码位收注册表 —— 同码两个实现 = 启动即炸 (toMap 重复键), 漏登记被
 * PayrollEngineRegistryGuardTest 对能力表逐码点名。计算主流程唯一取引擎入口。
 * 手填位随类型 7 收口退役 (V287), 引擎结果直接写列, 不再做手填相加/依据拼装。
 * 设置精简刀B V271: 企业设置考勤同步开关随表退役, 吃考勤类恒参与计算 (旧开态语义)。
 */
@Component
public class PayrollEngineCatalog {

    private final Map<PayrollItemValueKindEnum, PayrollItemEngine> registry;

    public PayrollEngineCatalog(List<PayrollItemEngine> engines) {
        this.registry = new EnumMap<>(PayrollItemValueKindEnum.class);
        this.registry.putAll(engines.stream()
                .collect(Collectors.toMap(PayrollItemEngine::kind, Function.identity())));
    }

    /** 本列求值 (金额分位规整; 手填位已退役, 引擎结果直接写列) */
    public Column evaluate(PayrollItemValueKindEnum kind, Input input) {
        Result result = engineOf(kind).compute(input);
        return input.column().withResult(PayrollCalcSupport.money(result.amount()), result.basis(),
                result.warning(), result.breakdown());
    }

    /** 按计算类型取引擎 (查无 = 程序性错误, SAL-1119) */
    public PayrollItemEngine engineOf(PayrollItemValueKindEnum kind) {
        return PayrollEngineErrorCode.CALC_ENGINE_MISSING.require(registry.get(kind));
    }
}

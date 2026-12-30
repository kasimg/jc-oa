package com.jc.oa.common.code;

import java.util.List;

/**
 * 发号域贡献点 (OPT-B2) —— 每域一个 {@code @Component} 实现 (原形状照聚合 contributor,
 * B9b 聚合壳退役后本接口独立在役)：聚合端点 {@link NextCodeController}
 * 只认本接口，不直连各域 Mapper (分层方向 §2.8-5 ①)。
 *
 * <p><b>入册门槛</b>：只有「前缀 + 递增序号」型单号入册。以下三类刻意不做，别往里加：</p>
 * <ul>
 * <li>按主键派生的号 —— 结算单 {@code SB-YYMM-Sxxxx}、付款许可 {@code PM-YYMM-Sxxxx}，
 * 供应商行还没建就无从派生，「下一个」语义不成立；</li>
 * <li>随机号 —— 变更申请 {@code SR+8 位 base36}、报销 {@code BXM+8 位}、流程表单
 * {@code FA-随机}，预览与落库必然不同；</li>
 * <li>项目号 {@code project-yyyyMMdd-N} —— 写路径按「最小空位」续位而非 max+1，
 * 并进本口径等于改它的判据 (行为变化)，不在借鉴行里顺手做。</li>
 * </ul>
 *
 * <p>实现约定：{@code next} 必须与写路径<b>共用同一个</b>生成函数，禁在这里重抄一遍
 * 前缀规则 —— 那正是本行要消灭的第二真相。</p>
 */
public interface NextCodeContributor {

    /** 本实现承接的发号域键 (即 query 参数 domain 的取值)；撞名 = 契约错误，聚合器启动即失败 */
    List<String> domains();

    /**
     * 该域发号预览要挂的目标域写点 (FX6 补闸) —— 有写点才配预览号，
     * 防任何登录账号枚举全站单号序列。点值 = 消费该号的写端点同款 {@code @RequiresPoint}。
     *
     * @param domain {@link #domains} 里的键
     */
    String point(String domain);

    /**
     * 该域服务端算出的下一个号。
     *
     * @param domain {@link #domains} 里的键
     * @param period {@code YYYY-MM} / {@code YYYYMM}；不吃期间的域可传空串。
     * 吃期间而传空 → 抛 {@link com.jc.oa.common.web.BizException}，不出残号
     */
    String next(String domain, String period);
}

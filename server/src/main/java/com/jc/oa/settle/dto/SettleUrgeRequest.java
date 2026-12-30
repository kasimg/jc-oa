package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 催促 PM (契约 §2 /urge-pm, urgePm): pm* month* channels? note? preview? expectTitle? expectBody?
 * note 是操作人在催促弹窗里填的说明, 作为模板变量代入服务端组装的站内信正文并原样落留痕;
 * channels 只认「站内消息」(空/缺省同, 企业微信/邮件 2026-11-07 拍板不做, 其它值 STL-0028 拒);
 * preview=true 只组装不发送不留痕; expectTitle/expectBody = 弹窗上一刻展示的预览原文, 带了就逐字比对,
 * 组装结果有变 (数据或模板刚更新) 即拒发 STL-0031 —— 服务端从不发前端传来的正文, 只拿它对账。
 */
public record SettleUrgeRequest(String pm, String month, List<String> channels, String note, Boolean preview,
        String expectTitle, String expectBody) {
}

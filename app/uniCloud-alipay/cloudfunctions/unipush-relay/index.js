'use strict';

/**
 * 嘉创 OA · UniPush 中继云函数（部署到关联的 uniCloud 支付宝云空间，并做 URL 化）。
 *
 * OA 后端的 PushService 把按用户聚合后的摘要推送到这里；中继仅负责认证和下发，
 * 不读取或复制 OA 的业务数据、权限和会话。
 */
const { readRelayConfig } = require('./config');

exports.main = async (event, context) => {
  if (event.httpMethod !== 'POST') return { code: 405, msg: 'POST only' };
  const config = readRelayConfig();
  if (!config.valid) return { code: 500, msg: 'UniPush 中继配置无效', error: config.error };
  let body;
  try { body = JSON.parse(event.body || '{}'); }
  catch { return { code: 400, msg: '请求体不是合法 JSON' }; }
  if (body.secret !== config.relaySecret) return { code: 403, msg: '共享密钥不对' };
  const uniPush = uniCloud.getPushManager({ appId: config.appId });

  // pushes: [{ cid: 'xxx' 或 ['xxx','yyy'], title, content, payload, forceNotification }]
  const pushes = Array.isArray(body.pushes) ? body.pushes.slice(0, 100) : [];
  let sent = 0;
  const errors = [];
  for (const p of pushes) {
    if (!p.cid || (Array.isArray(p.cid) && !p.cid.length)) continue;
    try {
      await uniPush.sendMessage({
        push_clientid: p.cid,
        title: String(p.title || '嘉创OA').slice(0, 50),
        content: String(p.content || '').slice(0, 200),
        payload: p.payload || {},
        // 透传 (false): app 端 receive 事件自渲染高重要性本地通知(横幅), Android 现行口径;
        // iOS 无本地渲染桥, 透传不显示任何横幅 —— 后端按 platform 置 true 改走系统通知消息。
        // 厂商离线通道开通后此参数按「在线透传/离线厂商通知」重新条件化 (厂商通道只收通知消息)。
        force_notification: p.forceNotification === true,
      });
      sent++;
    } catch (e) {
      errors.push({ cid: p.cid, error: String(e.message || e) });
    }
  }
  if (pushes.length && !sent && errors.length) {
    return { code: 500, msg: '全部下发失败', errors };
  }
  return { code: 0, sent, errors };
};

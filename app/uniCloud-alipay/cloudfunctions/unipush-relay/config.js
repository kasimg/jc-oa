'use strict';

const MIN_SECRET_LENGTH = 32;

function readRelayConfig(env = process.env) {
  const appId = String(env.UNIPUSH_APP_ID || '').trim();
  const relaySecret = String(env.PUSH_RELAY_SECRET || '').trim();

  if (!/^__UNI__\S+$/.test(appId)) {
    return { valid: false, error: 'UNIPUSH_APP_ID 未配置或不是 __UNI__ 开头的 DCloud 应用 appId' };
  }
  if (relaySecret.length < MIN_SECRET_LENGTH) {
    return { valid: false, error: `PUSH_RELAY_SECRET 必须至少 ${MIN_SECRET_LENGTH} 个字符` };
  }
  return { appId, relaySecret, valid: true };
}

module.exports = { readRelayConfig };

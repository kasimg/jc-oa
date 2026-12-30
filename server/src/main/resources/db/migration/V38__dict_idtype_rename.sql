-- 字典码正名: V9 落库蛇形 id_card_type 与前端契约漂移 (system.seed.ts/suppliers.ts 均消费驼峰
-- idType, SystemConstants.DISPLAY_CODES 白名单 19 键也是 idType) —— 双键并存根因:
-- DictService.snapshot 白名单发空 idType + putIfAbsent 把库码 id_card_type 连行再发一遍。
UPDATE sys_dict_type SET dict_type = 'idType' WHERE dict_type = 'id_card_type';
UPDATE sys_dict_data SET dict_type = 'idType' WHERE dict_type = 'id_card_type';

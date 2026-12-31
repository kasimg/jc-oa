-- ADR 0023: 受控上传文件归属表 (支撑草稿态审批/汇报附件上传人本人预览与行级读闸)
CREATE TABLE sys_file_upload_owner (
    rel_path VARCHAR(300) PRIMARY KEY,
    biz VARCHAR(32) NOT NULL,
    uploader_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE sys_file_upload_owner IS '受控上传文件归属表：记录附件落盘相对路径、业务域与上传人账号ID';
COMMENT ON COLUMN sys_file_upload_owner.rel_path IS '文件存储相对路径（与 FileStore 生成形状一致）';
COMMENT ON COLUMN sys_file_upload_owner.biz IS '业务域标识';
COMMENT ON COLUMN sys_file_upload_owner.uploader_id IS '上传者账号ID (sys_user.id)';
COMMENT ON COLUMN sys_file_upload_owner.created_at IS '上传登记时间';

CREATE INDEX idx_sys_file_upload_owner_biz_uploader
    ON sys_file_upload_owner (biz, uploader_id);

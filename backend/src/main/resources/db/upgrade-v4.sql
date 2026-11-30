-- =============================================================
-- v3 → v4 升级脚本（仅对已存在的旧库执行一次）
-- 新库直接跑 schema-mysql.sql 即可，不需要执行本文件
-- 用法：mysql -uroot -p campus_media < db/upgrade-v4.sql
-- =============================================================

-- 素材重复提交校验：记录文件内容 SHA-256
ALTER TABLE material
    ADD COLUMN file_hash VARCHAR(64) COMMENT '文件内容 SHA-256，用于重复提交校验',
    ADD KEY idx_material_hash (file_hash);

-- 老数据补指纹：每条素材按文件内容算 SHA-256 写回（容器内可用 sha256sum），示例：
--   sha256sum /app/data/uploads/2026/11/xxxx.jpg
--   UPDATE material SET file_hash = '<上一步输出的 hash>' WHERE id = <id>;
-- 不补的话查重只对新上传的素材生效。

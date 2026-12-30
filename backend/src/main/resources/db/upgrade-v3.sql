-- =============================================================
-- v2 → v3 升级脚本（仅对已存在的旧库执行一次）
-- 新库直接跑 schema-mysql.sql 即可，不需要执行本文件
-- 用法：mysql -uroot -p campus_media < db/upgrade-v3.sql
-- =============================================================

-- 身份与权限拆开：role 只表示身份（OWNER/TEACHER/STUDENT），
-- admin_flag 才表示有没有管理权限，学生也可以被授予管理员。
ALTER TABLE sys_user
    ADD COLUMN major      VARCHAR(80) COMMENT '专业',
    ADD COLUMN class_name VARCHAR(80) COMMENT '班级',
    ADD COLUMN admin_flag TINYINT     NOT NULL DEFAULT 0 COMMENT '1 具备管理员权限';

-- 旧数据迁移：原来的 ADMIN 拆成「老师 + 管理员」，超级管理员同样具备管理权限
UPDATE sys_user SET role = 'TEACHER' WHERE role = 'ADMIN';
UPDATE sys_user SET admin_flag = 1 WHERE role IN ('TEACHER', 'OWNER');

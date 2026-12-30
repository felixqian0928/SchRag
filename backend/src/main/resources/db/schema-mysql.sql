-- =============================================================
-- 基于多模态RAG的校园媒体智慧协作系统 —— MySQL 8.0 建表脚本
-- 字符集 utf8mb4，引擎 InnoDB
-- =============================================================

CREATE TABLE IF NOT EXISTS sys_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    username     VARCHAR(64)  NOT NULL COMMENT '登录账号',
    password     VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码',
    real_name    VARCHAR(64)  NOT NULL COMMENT '真实姓名',
    role         VARCHAR(20)  NOT NULL COMMENT '身份：OWNER 超级管理员 / TEACHER 老师 / STUDENT 学生',
    status       TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    gender       VARCHAR(10)  NOT NULL DEFAULT 'UNKNOWN' COMMENT 'MALE/FEMALE/OTHER/UNKNOWN',
    student_no   VARCHAR(40)  COMMENT '学号/工号',
    college      VARCHAR(80)  COMMENT '所属二级学院',
    major        VARCHAR(80)  COMMENT '专业（学生注册必填）',
    class_name   VARCHAR(80)  COMMENT '班级（学生注册必填）',
    admin_flag   TINYINT      NOT NULL DEFAULT 0 COMMENT '1 具备管理员权限（与身份独立）',
    avatar_path  VARCHAR(300) COMMENT '头像相对存储路径',
    work_status  VARCHAR(12)  NOT NULL DEFAULT 'WORKING' COMMENT 'WORKING 工作 / OFF 不工作',
    join_status  VARCHAR(12)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'PENDING 待填邀请码/APPLIED 待审批/ACTIVE 已加入/REJECTED 被拒绝',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username),
    KEY idx_user_role (role)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户（含个人基本信息与组织加入状态）';

CREATE TABLE IF NOT EXISTS role_change_log (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL COMMENT '被变更人',
    from_role   VARCHAR(20) NOT NULL,
    to_role     VARCHAR(20) NOT NULL,
    operator_id BIGINT      NOT NULL COMMENT '操作人',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_rcl_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='角色变更留痕';

CREATE TABLE IF NOT EXISTS activity (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    title       VARCHAR(120) NOT NULL COMMENT '活动名称',
    description VARCHAR(2000) COMMENT '活动简介',
    start_time  DATETIME COMMENT '活动时间',
    location    VARCHAR(120) COMMENT '活动地点',
    status      VARCHAR(20)  NOT NULL DEFAULT 'ONGOING' COMMENT 'ONGOING/ARCHIVED',
    created_by  BIGINT       NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_activity_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='活动（项目）';

CREATE TABLE IF NOT EXISTS work_node (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    activity_id BIGINT      NOT NULL,
    name        VARCHAR(120) NOT NULL COMMENT '节点名称',
    type        VARCHAR(30) NOT NULL COMMENT 'PRE_PROMOTION/ON_SITE/WRITING/LAYOUT/OTHER',
    assignee_id BIGINT      NOT NULL COMMENT '主负责人',
    start_time  DATETIME    COMMENT '工作开始时间，用于可用性与冲突判断',
    end_time    DATETIME    COMMENT '工作结束时间，用于可用性与冲突判断',
    status      VARCHAR(20) NOT NULL DEFAULT 'ASSIGNED' COMMENT 'ASSIGNED/IN_PROGRESS/DONE',
    remark      VARCHAR(500),
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_node_activity (activity_id),
    KEY idx_node_assignee (assignee_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='工作节点';

CREATE TABLE IF NOT EXISTS material (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    activity_id     BIGINT      NOT NULL,
    work_node_id    BIGINT      NOT NULL,
    uploader_id     BIGINT      NOT NULL,
    title           VARCHAR(120) NOT NULL COMMENT '素材标题',
    file_type       VARCHAR(20) NOT NULL COMMENT 'IMAGE/VIDEO/DOC',
    file_path       VARCHAR(300) NOT NULL COMMENT '相对存储路径',
    file_name       VARCHAR(200) NOT NULL COMMENT '原始文件名',
    file_size       BIGINT      NOT NULL DEFAULT 0,
    mime_type       VARCHAR(120),
    description     VARCHAR(2000) COMMENT '素材说明',
    current_version INT         NOT NULL DEFAULT 1 COMMENT '当前提交版本号',
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿/PENDING/APPROVED/REJECTED/ARCHIVED/DELETED',
    file_hash       VARCHAR(64) COMMENT '文件内容 SHA-256，用于重复提交校验',
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_material_status (status),
    KEY idx_material_hash (file_hash),
    KEY idx_material_activity (activity_id),
    KEY idx_material_node (work_node_id),
    KEY idx_material_uploader (uploader_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='素材主表（不含未审批入库的素材版本历史）';

CREATE TABLE IF NOT EXISTS material_version (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    material_id  BIGINT      NOT NULL,
    version_no   INT         NOT NULL,
    file_path    VARCHAR(300) NOT NULL,
    file_name    VARCHAR(200) NOT NULL,
    file_size    BIGINT      NOT NULL DEFAULT 0,
    mime_type    VARCHAR(120),
    description  VARCHAR(2000),
    change_note  VARCHAR(500) COMMENT '修改说明（驳回后重新提交必填其一：改内容或填说明）',
    submitted_by BIGINT      NOT NULL,
    submitted_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mv_material_version (material_id, version_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='素材版本链';

CREATE TABLE IF NOT EXISTS material_review (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    material_id    BIGINT      NOT NULL,
    version_no     INT         NOT NULL,
    reviewer_id    BIGINT      NOT NULL,
    result         VARCHAR(20) NOT NULL COMMENT 'APPROVED/REJECTED',
    reason         VARCHAR(500) COMMENT '驳回必填',
    is_self_review TINYINT     NOT NULL DEFAULT 0 COMMENT '1表示自审',
    reviewed_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_mr_material (material_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='素材审批记录（永不可改，留痕）';

CREATE TABLE IF NOT EXISTS material_tag (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    material_id BIGINT      NOT NULL,
    tag_name    VARCHAR(40) NOT NULL,
    source      VARCHAR(10) NOT NULL DEFAULT 'MANUAL' COMMENT 'AI 模型建议 / MANUAL 人工确认',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tag_material_name (material_id, tag_name),
    KEY idx_tag_name (tag_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='素材标签';

CREATE TABLE IF NOT EXISTS article (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    activity_id     BIGINT       NOT NULL,
    title           VARCHAR(200) NOT NULL,
    author_id       BIGINT       NOT NULL,
    current_version INT          NOT NULL DEFAULT 1,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_article_activity (activity_id),
    KEY idx_article_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='宣传稿';

CREATE TABLE IF NOT EXISTS article_version (
    id           BIGINT   NOT NULL AUTO_INCREMENT,
    article_id   BIGINT   NOT NULL,
    version_no   INT      NOT NULL,
    content      MEDIUMTEXT NOT NULL,
    change_note  VARCHAR(500),
    submitted_by BIGINT   NOT NULL,
    submitted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_av_article_version (article_id, version_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='稿件版本链';

CREATE TABLE IF NOT EXISTS article_review (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    article_id     BIGINT      NOT NULL,
    version_no     INT         NOT NULL,
    reviewer_id    BIGINT      NOT NULL,
    result         VARCHAR(20) NOT NULL,
    reason         VARCHAR(500),
    is_self_review TINYINT     NOT NULL DEFAULT 0,
    reviewed_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_ar_article (article_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='稿件审批记录';

CREATE TABLE IF NOT EXISTS notification (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    receiver_id BIGINT       NOT NULL,
    type        VARCHAR(30)  NOT NULL COMMENT 'MATERIAL_SUBMITTED/MATERIAL_APPROVED/MATERIAL_REJECTED/ARTICLE_SUBMITTED/ARTICLE_APPROVED/ARTICLE_REJECTED/ROLE_CHANGED/NODE_ASSIGNED',
    biz_id      BIGINT       NOT NULL,
    biz_type    VARCHAR(20)  NOT NULL COMMENT 'MATERIAL/ARTICLE/ACTIVITY/USER/NODE',
    content     VARCHAR(500) NOT NULL,
    is_read     TINYINT      NOT NULL DEFAULT 0,
    action_type VARCHAR(30)  NOT NULL COMMENT 'REVIEW_MATERIAL/EDIT_MATERIAL/REVIEW_ARTICLE/EDIT_ARTICLE/VIEW_ACTIVITY/VIEW_PROFILE',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notify_receiver (receiver_id, is_read)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='站内通知';

CREATE TABLE IF NOT EXISTS ai_task_log (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    material_id    BIGINT,
    task_type      VARCHAR(30)   NOT NULL COMMENT 'RECOGNIZE/TAG_SUGGEST/ARTICLE_DRAFT/ARTICLE_POLISH/EMBED',
    model_name     VARCHAR(80)   NOT NULL,
    input_summary  VARCHAR(500),
    output_summary VARCHAR(1000),
    operator_id    BIGINT,
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_ai_task_material (material_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='AI 调用留痕（用于核查 AI 可追溯）';

CREATE TABLE IF NOT EXISTS embedding_chunk (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    biz_type    VARCHAR(20)  NOT NULL COMMENT 'MATERIAL/ACTIVITY/ARTICLE',
    biz_id      BIGINT       NOT NULL,
    activity_id BIGINT       NOT NULL COMMENT '检索域，按活动隔离',
    content     VARCHAR(2000) NOT NULL COMMENT '参与检索的文本片段',
    vector_data TEXT         NOT NULL COMMENT '向量 JSON 数组',
    dim         INT          NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_emb_biz (biz_type, biz_id),
    KEY idx_emb_activity (activity_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='向量库（DB 落地实现，可替换 Chroma/Milvus）';

-- =============================================================
-- v2 新增：组织邀请码、加入申请、成员技能画像、工作队伍
-- =============================================================

CREATE TABLE IF NOT EXISTS organization (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(120) NOT NULL COMMENT '组织名称',
    invite_code VARCHAR(40)  NOT NULL COMMENT '加入邀请码，仅超级管理员/管理员可见',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_org_invite_code (invite_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='组织（单组织部署，只存一行）';

CREATE TABLE IF NOT EXISTS join_application (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL COMMENT '申请人',
    invite_code   VARCHAR(40)  NOT NULL COMMENT '提交时填写的邀请码',
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    apply_remark  VARCHAR(500) COMMENT '申请说明',
    review_reason VARCHAR(500) COMMENT '拒绝理由',
    reviewer_id   BIGINT       COMMENT '审批人',
    reviewed_at   DATETIME,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_join_user (user_id),
    KEY idx_join_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='加入组织申请（仅超级管理员/管理员可见与审批）';

CREATE TABLE IF NOT EXISTS member_profile (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    user_id        BIGINT      NOT NULL,
    specialties    VARCHAR(500) COMMENT '个人特长，逗号分隔',
    work_intents   VARCHAR(500) COMMENT '工作意向，逗号分隔：摄影/摄像/写稿/剪辑/设计/采访/主持/排版',
    daily_hours    DECIMAL(4, 1) COMMENT '每天愿意投入的小时数',
    available_from DATE        COMMENT '愿意参与起始日期',
    available_to   DATE        COMMENT '愿意参与结束日期',
    work_experience TEXT       COMMENT '工作经历（选填）',
    created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_profile_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='成员档案（技能画像，用于标签提炼与人员推荐）';

CREATE TABLE IF NOT EXISTS member_skill (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    skill_name  VARCHAR(40) NOT NULL COMMENT '技能名，如 摄影/视频剪辑/新闻写作',
    proficiency TINYINT     NOT NULL DEFAULT 3 COMMENT '熟练度 1-5',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_skill_user_name (user_id, skill_name),
    KEY idx_skill_name (skill_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='成员技能及熟练度';

CREATE TABLE IF NOT EXISTS node_worker (
    id             BIGINT   NOT NULL AUTO_INCREMENT,
    node_id        BIGINT   NOT NULL,
    user_id        BIGINT   NOT NULL,
    assigned_by    BIGINT   NOT NULL,
    force_assigned TINYINT  NOT NULL DEFAULT 0 COMMENT '1=已知时间冲突仍强制指派',
    assigned_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_nw_node_user (node_id, user_id),
    KEY idx_nw_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='工作节点工作队伍（多人指派，主负责人仍记在 work_node.assignee_id）';

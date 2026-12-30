# 基于多模态 RAG 的校园媒体智慧协作系统

面向校园媒体中心的垂直业务系统，主链路为：

**活动建项 → 工作节点派工 → 学生提交素材 → 管理员审批入库 → AI 识别打标与宣传稿辅助生成 → 归档检索**

两条不可逾越的硬规则：

1. **素材必须审批通过才进正式素材库**，草稿只在「我的提交」可见，待审批/被驳回的素材只在「我的提交」和「审批中心」可见；
2. **AI 只做识别、打标、生成建议，不参与审批**。所有 AI 产出都带 `aiGenerated` 与提示文案，审批动作只能由人点击完成。

---

## 界面预览

截图取自本地 Docker Compose 完整形态（MySQL 8.0 + Redis 7 + RAG 服务 + Spring Boot + Nginx），
数据为 `scripts/seed_demo_data.py` 灌入的演示活动。演示账号 `owner` / `admin` / `student`，密码均为 `123456`。

**登录页**：左侧介绍产品能力（活动建项、多模态素材识别、稿件协同），右侧放登录 / 注册表单；窄屏自动收成单栏。

![登录页](docs/screenshots/01-login.jpg)

**工作台**：待审批数、未读通知、进行中活动与「我负责的工作节点」聚合在一屏，所有数字都来自真实业务表。

![工作台](docs/screenshots/02-dashboard.jpg)

**活动管理**：一行看清一个活动的节点 / 素材 / 稿件数量与待审批数，活动可归档。

![活动管理](docs/screenshots/03-activities.jpg)

**活动详情**：工作节点派工（现场实拍、宣传稿撰写…）、已入库素材及其 AI 标签；未审批的素材不会出现在这里。

![活动详情](docs/screenshots/04-activity-detail.jpg)

**正式素材库**：只有审批通过的素材才能入库，支持结构化筛选 + 图片/视频/文档预览。

![正式素材库](docs/screenshots/05-material-library.jpg)

**AI 语义检索**：直接用一句自然语言描述需求，RAG 服务在「已入库素材 + 已通过稿件 + 活动信息」里检索并给出相似度，
每条结果都带来源与 AI 生成的内容说明。

![AI 语义检索](docs/screenshots/06-semantic-search.jpg)

**审批中心**：素材待审批与稿件待审核分开；通过即入库并写入向量库，驳回必须填理由。

![审批中心](docs/screenshots/07-review-center.jpg)

**宣传稿**：稿件与素材共用同一套审批状态机（草稿 / 待审核 / 已通过 / 已驳回），驳回理由直接显示在列表里。

![宣传稿列表](docs/screenshots/08-articles.jpg)

**稿件编辑**：右侧「问问 AI」可基于已入库素材生成初稿或润色，可引用的素材会连标签一起列出，左侧是正文与字数，
下方是版本记录——AI 只产出建议，提交审核仍需人工点击。

![稿件编辑](docs/screenshots/09-article-editor.jpg)

**组织与成员**：邀请码加入组织；身份（学生 / 老师）与管理权限是两个字段，标签由档案自动提炼，供指派时参考。

![组织与成员](docs/screenshots/10-members.jpg)

**学生视角「我的提交」**：学生只看得到自己的草稿、待审批与被驳回素材，驳回理由可见，可修改后重新提交。

![我的提交](docs/screenshots/11-my-submissions.jpg)

---

## 一、技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Java 17 + Spring Boot 3.2.5 + Spring Security + JWT + MyBatis-Plus 3.5.7 |
| 数据库 | MySQL 8.0（正式形态，`schema-mysql.sql` 已在 MySQL 8.0.23 实测建库建表） / H2（免安装演示，MySQL 兼容模式） |
| 缓存 | Redis 7（未读通知数缓存、JWT 注销黑名单；连接失败自动回退数据库） |
| 文件存储 | 本地磁盘（`app.storage.root`，默认 `backend/data/uploads`），白名单校验扩展名与大小 |
| 前端 | Vue 3 + TypeScript + Vite + Element Plus + Pinia + Vue Router + Axios |
| AI | OpenAI 兼容协议客户端（DeepSeek / 通义千问 / Ollama 均可），视觉模型走 `qwen3-vl-plus`（可配） |
| RAG 服务 | Python 3.12 + FastAPI + LangChain + Chroma，独立微服务（`ai-service/`） |
| 向量库 | Chroma（检索索引）+ MySQL `embedding_chunk`（兜底向量表，Chroma 不可用时自动回退） |
| 文档抽取 | PDFBox（PDF）+ Apache POI（DOCX 与旧版 DOC）+ 纯文本 |
| 部署 | Docker Compose（MySQL + Redis + RAG 服务 + 后端 + 前端）+ Nginx |
| 接口文档 | springdoc-openapi（Swagger UI） |

## 二、目录结构

```
SchRAG/
├── backend/                     # Spring Boot 后端
│   ├── src/main/java/com/campus/media/
│   │   ├── ai/                  # 多模态识别、embedding、向量库路由、RAG、Chroma 客户端
│   │   ├── bootstrap/           # 初始账号与演示数据
│   │   ├── common/              # 统一响应、异常、出参 VO
│   │   ├── config/              # 安全、MyBatis-Plus、Jackson、OpenAPI
│   │   ├── controller/          # REST 接口
│   │   ├── domain/              # 实体（14 张表）
│   │   ├── mapper/              # MyBatis-Plus Mapper
│   │   ├── security/            # JWT 过滤链、角色枚举
│   │   ├── service/             # 业务服务（审批状态机、权限、通知、Redis 缓存）
│   │   └── storage/             # 素材文件存储
│   └── src/main/resources/db/   # schema-mysql.sql / schema-h2.sql
├── ai-service/                  # Python RAG 微服务
│   ├── app.py                   # FastAPI + LangChain + Chroma（切片/向量化/检索）
│   ├── requirements.txt
│   └── data/chroma/             # 向量库持久化目录（运行时生成，已 gitignore）
├── frontend/                    # Vue 3 前端
│   └── src/{api,components,router,store,utils,views}
├── scripts/smoke_test.py        # 端到端冒烟测试（41 项断言）
├── scripts/smoke_test_member.py # 成员/邀请码/档案/指派链路冒烟测试（42 项断言）
├── docker-compose.yml           # MySQL + Redis + RAG + 后端 + 前端一键起
└── README.md
```

## 三、快速开始

### 0. 环境要求

| 组件 | 版本 | 用途 |
| --- | --- | --- |
| JDK | 17+ | 后端编译与运行（本机若默认是 JDK 8，请把 `JAVA_HOME` 指向 JDK 17） |
| Maven | 3.6.3+ | 后端构建 |
| Node.js | 18+ | 前端构建 |
| MySQL | 8.0 | 正式数据库（H2 演示模式不需要） |
| Redis | 7.x | 未读数缓存 + 注销黑名单（不可用时自动降级） |
| Python | 3.10+ | RAG 检索微服务（不可用时后端回退数据库向量表） |

### 1. 启动 RAG 检索服务（Python + LangChain + Chroma）

```bash
cd ai-service
python -m venv .venv
.venv\Scripts\pip install -r requirements.txt      # Windows；Linux/macOS 用 .venv/bin/pip
.venv\Scripts\python app.py                       # 监听 127.0.0.1:8000
```

- 健康检查：`GET http://127.0.0.1:8000/health`，返回切片数量与当前向量化方式
- 向量库落地在 `ai-service/data/chroma/`，首次启动自动创建
- 不启动这个服务也能跑通全流程：后端会自动回退到 MySQL 的 `embedding_chunk` 表做余弦检索

### 2. 启动 Redis（可选但推荐）

```bash
redis-server                       # 默认 127.0.0.1:6379
# 或 Windows 服务方式安装后：net start Redis
```

不启动也能用：缓存与黑名单会静默降级，未读数直接查库。

### 3. 后端：连接 MySQL 8.0（题设要求的正式形态）

```bash
cd backend
mvn -DskipTests package
# 环境变量按需覆盖，默认 root/123456、库名 campus_media（会自动建库建表）
export MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_USER=root MYSQL_PASSWORD=你的密码
java -jar target/campus-media.jar --spring.profiles.active=mysql
```

建表脚本：`backend/src/main/resources/db/schema-mysql.sql`（InnoDB / utf8mb4 / 含二级索引与字段注释，可直接写进论文的数据库设计章节）。
已有 v1 旧库升级：先执行一次 `db/upgrade-v2.sql`（补 6 个用户字段、2 个节点字段与 5 张新表），新库不需要。
另有 `db/schema-h2.sql` 是同一套表结构的 H2 兼容版本，仅用于免安装演示。

Redis 与 RAG 服务的地址都可用环境变量覆盖：

```bash
REDIS_HOST=127.0.0.1 REDIS_PORT=6379
AI_RAG_PROVIDER=chroma AI_RAG_BASE_URL=http://127.0.0.1:8000
```

`AI_RAG_PROVIDER=db` 可强制只用数据库向量表（不依赖 Python 服务）。

### 4. 后端：零依赖演示模式（可选）

默认 profile 为 `dev`，使用 H2 文件数据库，**不需要安装 MySQL、Redis 或 Python**：

```bash
cd backend
mvn spring-boot:run
# 或先打包再运行
mvn -DskipTests package && java -jar target/campus-media.jar
```

启动后：
- 接口地址：`http://localhost:8080/api`
- 接口文档：`http://localhost:8080/swagger-ui.html`
- H2 控制台：`http://localhost:8080/h2-console`（JDBC URL：`jdbc:h2:file:./data/h2/campus_media`，用户 `sa`，密码空）

### 5. 前端

```bash
cd frontend
npm install
npm run dev        # 开发：http://localhost:5173，/api 已代理到 8080
npm run build      # 生产构建，产物在 dist/
npm run type-check # vue-tsc 类型检查
```

### 6. Docker Compose 一键部署

```bash
docker compose up -d --build
# 前端 http://localhost      后端 http://localhost:8080
# RAG 服务 http://localhost:8000/health
```

会一并启动 MySQL、Redis、Python RAG 服务、后端与 Nginx 前端。
可通过环境变量注入 Key：`AI_API_KEY=xxx AI_VISION_API_KEY=yyy AI_EMBED_API_KEY=zzz docker compose up -d`。

### 7. 初始账号（首次启动自动创建，密码均为 `123456`）

| 账号 | 身份 | 管理权限 | 说明 |
| --- | --- | --- | --- |
| `owner` | 超级管理员 | 有（天然） | 全部权限，可审批任何人的素材（含自审），可改身份、授/撤管理员 |
| `admin` | 老师 | 有 | 建活动、派工、审批学生素材；不能审批超级管理员提交的内容 |
| `student` | 学生 | 无 | 只看被指派的节点，可提交素材、修改被驳回的素材 |
| `student2` | 学生 | 无 | 同上，用于演示多人协同 |

**身份与管理权限是两件事**（`sys_user.role` 与 `sys_user.admin_flag`）：身份只有 超级管理员 / 老师 / 学生，
决定你是老师还是学生；管理权限单独授予，所以「老师默认不一定能管理」，「学生被授予后也能审批与管人」。
超级管理员在「组织与成员 → 用户与角色」里可以同时改身份和授/撤管理员，变更即时生效（后端每次请求都按库里的权限判定）。

组织邀请码默认 **`CAMPUS2025`**（首次启动写入 `organization` 表）。演示账号已预填学院、学号与档案技能，可直接体验「选择工作者 / AI 推荐」。

> 演示数据开关：`app.bootstrap.enabled` / `app.bootstrap.demo-data`。正式环境请关掉 demo 数据、改密码并更换邀请码。

## 四、AI 配置（可完全离线运行）

AI 全部走 OpenAI 兼容协议，**不配 Key 也能跑通全流程**（自动降级为本地规则/模板，界面上会明确标注「未配置大模型」）。

| 环境变量 | 用途 | 不配置时的行为 |
| --- | --- | --- |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_CHAT_MODEL` | 文本模型：打标、宣传稿生成、润色 | 关键词规则打标 + 本地模板撰稿（仍会引用检索到的素材） |
| `AI_VISION_BASE_URL` / `AI_VISION_API_KEY` / `AI_VISION_MODEL` | 视觉模型：图片识别 + 视频抽帧识别 | 退化为「文件名 + 学生说明 + 关键词规则」 |
| `app.ai.embedding.provider=local`（默认） | 向量化 | 本地哈希向量（中日韩字符二元组 + 带符号哈希，L2 归一化），零依赖可离线检索 |
| `app.ai.embedding.provider=remote` + `AI_EMBED_*` | 真实 embedding 模型 | 调用失败自动回退本地哈希向量 |
| `AI_RAG_PROVIDER=chroma`（默认） / `db` | 检索走 Chroma 还是数据库向量表 | `chroma` 时 RAG 服务不可用会自动回退 `db` |
| `AI_RAG_BASE_URL` | Python RAG 服务地址，默认 `http://127.0.0.1:8000` | 连不上即回退数据库向量表 |
| `REDIS_ENABLED` / `REDIS_HOST` / `REDIS_PORT` | Redis 缓存开关与地址 | 关闭或连不上时未读数直接查库、注销黑名单失效 |

向量化方式在 Python 侧同样可配：设置 `AI_EMBED_API_KEY` 后，RAG 服务会把本地哈希向量切换为真实的 OpenAI 兼容 embedding 模型（如 `text-embedding-v3`）。

调用任一模型都会写入 `ai_task_log`（素材、任务类型、模型名、输入/输出摘要、操作人），用于说明「AI 可追溯」。

## 五、核心业务与规则实现

### 组织加入与成员档案

```
注册（选身份：学生 / 老师；填姓名/性别/学号或工号/学院，学生另填专业与班级，可选头像）
→ joinStatus=PENDING → 用组织邀请码提交申请
→ 有管理权限的账号在「通知中心」或「组织与成员」页同意/拒绝 → APPROVED 后 joinStatus=ACTIVE
→ 首次进入系统弹出「完善个人档案」→ 填技能（含熟练度）、意向、可投入时间、可参与年月段
```

- 邀请码只对具备管理权限的账号（超级管理员与被授予管理员的人）可见（`GET /api/org/invite`），可更换，旧码立即失效；
- 未入组的账号（学生与老师一样）除登录态、加入申请、个人档案、头像与通知外，业务接口一律被后端拦截（403），不依赖前端隐藏菜单；
- 档案会被提炼成标签：`技能·熟练度`（如 `摄影·精通`）、`意向·方向`、`特长·xxx`，老师指派时可见；
- 拒绝加入必须填写理由；被拒后可再次提交申请。

### 工作状态与指派可用性

- 每个学生有「工作 / 不工作」开关（`sys_user.work_status`，本人切换，默认 `WORKING`）；
- 可用性不落库，按「工作开关 + 所选时间段内未完成节点的重叠」实时推算：
  `IDLE 空闲（绿）` / `BUSY 忙碌（红）` / `OFF 不工作（灰）`；
- 忙碌学生仍可指派，但前端先弹「该学生在对应时间段内有其他工作，请确认是否再指派 TA」，
  后端在 `force=false` 时返回 409 拒绝，`force=true` 才写入并记 `node_worker.force_assigned=1`；
- 工作队伍 = 主负责人（`work_node.assignee_id`）∪ `node_worker`，一个节点可多人；
  主负责人不能被「移除队伍成员」删掉，需在编辑里改派；
- 工作队伍成员同样可以在该节点提交素材、在该活动撰写稿件、看到「我的工作节点」。

### AI 指派分析

`GET /api/nodes/{id}/candidates?start=&end=` 返回：

- 活动/节点理解（`analysis`）、人选要点（`keyPoints`）、所需技能（`requiredSkills`）；
- 候选人列表：档案标签、可用性、冲突节点、匹配分、AI 适配简述、是否「AI 推荐」；
- 候选人**只能来自数据库里已入组的真实学生**，AI 只做打分与一句话评语，不自动指派；
- 未配置 `AI_API_KEY` 时退化为本地规则（技能/意向命中 + 空闲优先），界面标注「本地规则分析」；
- 每次调用写入 `ai_task_log`（`task_type=ASSIGN_ANALYZE`）。

### 审批状态机

```
素材：DRAFT（上传 + AI 识别打标）──学生确认标签后提交──> PENDING ──通过──> APPROVED（入库 + 写入向量库）
        └──驳回（必填理由）──> REJECTED ──改文件/改说明/填修改说明任一（版本+1）──> PENDING
稿件：DRAFT ──提交──> PENDING ──通过──> APPROVED / ──驳回──> REJECTED ──改正文或填修改说明──> PENDING
```

### 权限硬规则（`PermissionService` + 各 Service）

- 只有具备管理权限的账号（超级管理员 + 被授予管理员的人）能审批；普通成员调用审批接口直接 403；
- **非超级管理员不能审批超级管理员提交的素材/稿件**（即使对方是老师且被授予了管理员）；
- 超级管理员提交的内容由超级管理员自审，记录 `is_self_review=1`，前端展示「自审」标记；
- 审批人 == 提交人时同样打 `自审` 标记；
- 身份变更与管理员权限变更只影响之后的操作，历史审批记录不改写（`role_change_log` 留痕）；
- 身份或权限以数据库为准：JWT 里虽然带着 `role`/`admin`，但每个请求都会重新读库，撤销权限立即生效；
- 只能在自己负责（主负责人或工作队伍成员）的节点下提交素材；**超级管理员例外：可以给任何活动的任何节点代传素材**；只能修改自己被驳回的素材；
- 「我的节点」页对超级管理员返回全部节点，对其他角色只返回自己被指派的节点；
- 用户列表、待审批队列、全局待审数量只对有管理权限的账号开放；
- 工作节点状态只由有管理权限的账号推进，普通成员只能查看；
- 归档前置条件：所有工作节点已完成、没有待审批的素材与稿件；
- 归档后活动冻结：不能新增节点、不能提交、不能审批；素材库检索入口保留；
- 未加入组织（`join_status != ACTIVE`）的账号由 `JwtAuthenticationFilter` 直接拦截，无法绕过前端；
- 指派/移除工作者、查看候选人只能由有管理权限的账号操作；普通成员只能看到自己参与的工作队伍；
- 候选人列表会标注 `assigned=true`（已在当前节点队伍里），前端显示「已指派」而不是重复的指派按钮。

### 版本链与留痕

每次提交生成 `material_version` / `article_version` 记录（版本号、文件、说明、修改说明、提交人、时间）；每次审批生成 `material_review` / `article_review`（版本号、审批人、结果、理由、是否自审、时间）。审批记录**只增不改**，被驳回后重新提交不会覆盖上一版的审批意见。

### 通知

派工、加入工作队伍、加入申请、加入审批结果、待审批、审批通过、审批驳回、角色变更都会写 `notification`，前端 30 秒轮询未读角标；点击通知先按 `action_type` 跳转，目标接口仍会二次鉴权。加入申请通知在通知中心可直接「同意 / 拒绝」。

## 六、接口概览

| 模块 | 主要接口 |
| --- | --- |
| 认证 | `POST /api/auth/register`（JSON 或 multipart，multipart 可带头像与个人信息）、`POST /api/auth/login`、`GET /api/auth/me` |
| 用户与角色 | `GET /api/users`、`PATCH /api/users/{id}/role`（改身份）、`PATCH /api/users/{id}/admin`（授/撤管理员） |
| 组织与加入 | `GET/PUT /api/org/invite`、`POST /api/org/apply`、`GET /api/org/application/mine`、`GET /api/org/applications`、`POST /api/org/applications/{id}/review` |
| 个人档案 | `GET /api/profile/me`、`GET /api/profile/{userId}`、`GET /api/profile/members`、`PUT /api/profile`、`PATCH /api/profile/work-status` |
| 活动 | `GET/POST /api/activities`、`GET/PUT /api/activities/{id}`、`POST /api/activities/{id}/archive` |
| 工作节点 | `GET /api/activities/{id}/nodes`、`POST /api/activities/{id}/nodes`、`GET /api/nodes/mine`、`PATCH /api/nodes/{id}/status`、`GET /api/nodes/{id}/candidates`（AI 分析+候选人）、`GET/POST /api/nodes/{id}/workers`、`DELETE /api/nodes/{id}/workers/{userId}` |
| 素材 | `POST /api/materials`（multipart，`files` 可传多个文件一次成批建草稿，返回素材数组；兼容旧的单个 `file` 字段）、`POST /api/materials/{id}/submit`（提交审批）、`POST /api/materials/{id}/resubmit`、`POST /api/materials/{id}/review`、`GET /api/materials/library`、`GET /api/materials/mine`、`GET /api/materials/pending`、`GET /api/materials/{id}/versions|reviews` |
| 标签 | `POST /api/materials/{id}/tags`、`DELETE /api/materials/{id}/tags/{tagName}` |
| 稿件 | `POST /api/articles`、`PUT /api/articles/{id}`、`POST /api/articles/{id}/submit`、`POST /api/articles/{id}/review`、`GET /api/articles/pending` |
| AI | `POST /api/ai/materials/{id}/tags`、`GET /api/ai/search`（`query` 必填，可选 `activityId`、`bizType=MATERIAL/ARTICLE/ACTIVITY`、`fileType`、`tag`、`from`/`to`（ISO 时间）、`topK`）、`POST /api/ai/articles/draft`、`POST /api/ai/articles/polish`、`GET /api/ai/tasks` |
| 通知 | `GET /api/notifications`、`GET /api/notifications/unread-count`、`POST /api/notifications/{id}/read`、`POST /api/notifications/read-all` |
| 文件 | `GET /api/files/material/{id}`（图片/视频用 `?token=` 支持 `<img>` 直接展示，视频支持 Range）、`GET /api/files/material/{id}/thumbnail`（视频首帧封面，抽不出来回 404）、`GET /api/files/avatar/{userId}`（头像） |

## 七、冒烟测试

后端启动后执行（会真实走完整个业务链路，并断言关键规则）：

```bash
python scripts/smoke_test.py
```

覆盖 46 项断言：三角色登录 → 学生读接口受限(403) → 建活动/派工 → 学生不能推进节点状态 → 上传草稿（不进库/不进待审）→ AI 打标 → 确认后提交审批 → 驳回必填理由 → 只填修改说明可重提 → 未改内容不能重提 → 换文件重提（版本链）→ 审批入库 → 语义检索命中 → 检索按素材类型/标签/时间/业务类型过滤 → RAG 初稿（引用已入库素材）→ 稿件审核 → 稿件未改不能重提 → 管理员审批超级管理员素材被拒(403) + 待审列表隔离 → 超级管理员自审打标 → 节点未完成不能归档 → 完成节点后归档 → 归档后禁止新增 → AI 留痕。

两个冒烟脚本都会真的往库里写数据，跑完用清理脚本收尾（默认只预览）：

```bash
python scripts/cleanup_smoke_data.py          # 列出将删除的活动与各表行数
python scripts/cleanup_smoke_data.py --yes    # 13 张表 + 上传文件 + Chroma 切片一起删
```

成员与指派链路（注册带头像 → 邀请码入组 → 通知审批 → 档案/标签 → 候选人 → 忙碌二次确认 → 工作状态）：

```bash
python scripts/smoke_test_member.py
```

最近一次运行结果：`smoke_test.py` `PASS=46 FAIL=0`（2026-11-27，Docker 完整形态：MySQL 8 + Redis + Chroma + 后端 + Nginx，真实 `qwen-plus`）；
`smoke_test_member.py` `PASS=42 FAIL=0`（2026-11-25，H2 dev 模式、无 AI Key 的本地降级环境）。

> 本机若开着系统代理，urllib 可能把 localhost 也走代理。脚本已显式绕过代理；
> 手工调试时可用 `no_proxy=localhost,127.0.0.1`。

## 八、与题设的取舍说明

| 题设 | 实现 | 原因 |
| --- | --- | --- |
| 向量库 Milvus / Qdrant / 其他可用向量库 | 用 Chroma（独立 Python 微服务），MySQL `embedding_chunk` 作为兜底向量表 | 题设允许「其他可用向量库」；Chroma 部署最轻，Windows 免 Docker 也能跑，双写 + 自动回退保证服务没起时链路不断 |
| AI 集成「可使用 LangChain4j」 | Java 侧自写 OpenAI 兼容客户端 + Python 3.12 + FastAPI + LangChain 微服务 | 题设只是允许使用 LangChain4j，并未限定实现；本项目自行扩展 Python 微服务，Java 侧只保留编排、调用与降级，理由是多模态切片/向量化生态更成熟 |
| Redis（可选） | 已引入：未读数缓存 + JWT 注销黑名单 | 高频读低频写，收益明确；连接失败自动降级，不影响可用性 |
| MinIO 或本地文件存储 | 本地文件存储（含类型/大小/后缀白名单） | 题设给了二选一；本地存储便于离线演示，`FileStorageService` 可换 MinIO 实现 |
| 多模态识别：本地 BLIP/CLIP 或 API | 只走视觉大模型 API（默认 `qwen3-vl-plus`，可配） | 题设允许二选一；本地部署视觉模型对运行机器负担过重 |
| 前端文件上传组件 | Element Plus `el-upload` 先上传为草稿 → AI 打标 → 学生确认标签 → 提交审批 | 让学生先看到并确认 AI 建议再提交，符合「建议需人工确认」 |
| 视频内容识别 | 抽帧识别：先用 JCodec 纯 Java 解码，解不了的编码（H.265/HEVC、AV1、ProRes 等）自动回退 ffmpeg，按时间取 3 帧交视觉模型 | 两条路都失败时回退到「文件名 + 说明」推断 |

## 九、已知限制

- 视频抽帧先走 JCodec（纯 Java，H.264/MP4 直接可解），JCodec 解不了的编码（H.265/HEVC、AV1、ProRes）由镜像里的 ffmpeg 兜底；两者都失败才回退到「文件名 + 说明」推断并在界面提示；不做音频识别；
- `.doc` 只支持 Word 97-2003 格式（HWPF），Word 95 及更早版本会抽取失败并给出告警，不影响人工流程。
- RAG 服务默认用本地哈希向量，只保证「能用、可离线」；语义精度弱于真实 embedding，正式使用请给 RAG 服务配 `AI_EMBED_API_KEY`（Java 侧同理由 `app.ai.embedding.provider=remote` 控制）。
- RAG 服务是额外进程；不启动时后端自动回退 `embedding_chunk` 表，功能可用但检索质量下降。
- Redis 不可用时未读数缓存与注销黑名单失效（token 只能靠过期失效），业务不受影响。
- Docker Compose 配置已按 MySQL + Redis + RAG + 后端 + 前端编排，但需在装有 Docker 的环境执行一次 `docker compose up -d --build` 验证镜像构建。
- 默认 JWT 密钥与初始密码仅用于开发演示，上线前务必通过 `JWT_SECRET` 与改密替换。

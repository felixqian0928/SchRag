# AGENTS.md

## 运行项目：固定用 Docker Compose 完整形态

用户要求「打开运行项目」时，一律使用仓库根目录的 `docker-compose.yml` 完整形态
（MySQL 8.0 + Redis 7 + Python RAG 服务 + Spring Boot 后端 + Nginx 前端），
**不要**退回 H2 `dev` profile 或 `npm run dev` 的开发模式。

```bash
docker compose up -d --build     # 启动（带构建，保证镜像与当前代码一致）
docker compose ps                # 查看状态
docker compose down              # 停止，保留数据卷
docker compose logs -f backend   # 排查后端问题
```

- 前置：Docker Desktop 未运行会报 `npipe:////./pipe/dockerDesktopLinuxEngine` 连不上。
  先执行 `cmd //c start "" "C:\Program Files\Docker\Docker\Docker Desktop.exe"`，
  再轮询 `docker info` 直到可用。
- 端口：前端 `http://localhost`（80）、后端 `http://localhost:8080`、
  Swagger `http://localhost:8080/swagger-ui.html`、RAG `http://localhost:8000/health`、
  MySQL 映射 `3307`、Redis 映射 `6380`。启动前确认这些端口空闲。
- 账号：`owner` / `admin` / `student` / `student2`，密码均 `123456`；组织邀请码 `CAMPUS2025`。
  `admin` 是「老师身份 + 管理员权限」，`student` 是「学生身份、无管理权限」——身份（role）和
  管理权限（`sys_user.admin_flag`）是分开的两个字段，别把 role 当权限用。
  老库升级用 `backend/src/main/resources/db/upgrade-v3.sql`（新增 major/class_name/admin_flag
  并把原 ADMIN 迁成 TEACHER + admin_flag=1）、`upgrade-v4.sql`（material 新增 file_hash，
  用于「同一个文件不可重复提交」校验；老数据要顺带补指纹，否则查重对旧素材不生效）。
- AI Key 走根目录 `.env`（已被 gitignore，不要读取或提交）；未配置时自动降级为本地规则/模板。

## AI 调用与容器网络

- 后端/RAG 的所有出网调用（视觉识别、embedding、文本生成）都从容器里发起。**容器出网只跟 Docker
  Desktop 的代理设置走**：`ProxyHTTPMode` 为 `manual` 时必须指向一个真实在跑的代理，写死 IP 换网络就会失效
  （2026-11-30 就是这个原因导致所有 AI 降级成本地规则）。本机现在设成 `system`（Windows 系统代理关闭 = 直连）。
- 出网自检：`docker exec campus-backend curl -s -o /dev/null -w "%{http_code}\n" https://dashscope.aliyuncs.com/compatible-mode/v1/models`
  —— `401` 表示容器能出网（只是没带 Key），`000` 表示出不去。
- 识别失败时界面会显示具体原因（图片太小、网络超时、Key 无效、模型下线），配合
  `docker compose logs backend` 里的 `大模型调用失败（模型名）` 一起看。

## 本机 JDK

系统 `JAVA_HOME` 指向 JDK 8，项目需要 17。宿主机上直接编译/运行后端时用
`C:\Users\Lenovo\.jdks\ms-17.0.16`（Docker 构建在镜像内自带 JDK 17，不受影响）。

## 改后端代码后怎么重建（Docker Hub 不可用时的退路）

本机访问 Docker Hub 会超时（`auth.docker.io` 连接失败），`docker compose build` 拉不到
`maven:3.9-eclipse-temurin-17`、`node:20-alpine` 这两个构建阶段镜像，会直接报
`failed to fetch anonymous token`。已验证可用的替代路径：

```bash
# 1) 宿主机编译（Maven 3.6.3，~/.m2 已缓存依赖，走阿里云镜像）
#    必须带 clean：VS Code Java 扩展会往 target/classes 里写它自己编译的产物，
#    源码有编译错误时留下的是 ECJ 桩类（class 里含 "Unresolved compilation problems"），
#    不 clean 会被打进 jar，容器启动报 NoClassDefFoundError: XXX
cd backend
JAVA_HOME="C:/Users/Lenovo/.jdks/ms-17.0.16" \
  /e/apache-maven-3.6.3/apache-maven-3.6.3/bin/mvn -B -DskipTests clean package

# 2) 用运行态基础镜像（本地已有 eclipse-temurin:17-jre）打运行镜像
#    backend/.dockerignore 排除了 target，所以构建上下文取 backend/target，jar 用 COPY 相对路径
#    运行镜像必须装 ffmpeg：JCodec 只解 H.264，手机拍的 H.265 视频要靠 ffmpeg 兜底抽帧，
#    少了它 AI 识别会退化成「按文件名推断」（与 backend/Dockerfile 的运行阶段保持一致）。
#    Ubuntu 官方源在这台机器上只有 ~135 KB/s 且偶发 502，所以先切阿里云镜像再装
cd target
printf '%s\n' 'FROM eclipse-temurin:17-jre' 'WORKDIR /app' 'ENV TZ=Asia/Shanghai' \
  "RUN sed -i -e 's|http://archive.ubuntu.com/ubuntu|https://mirrors.aliyun.com/ubuntu|g' -e 's|http://security.ubuntu.com/ubuntu|https://mirrors.aliyun.com/ubuntu|g' /etc/apt/sources.list.d/ubuntu.sources && apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*" \
  'COPY campus-media.jar app.jar' 'EXPOSE 8080' 'ENTRYPOINT ["java","-jar","app.jar"]' > /tmp/runtime.Dockerfile
docker build -t schrag-backend:latest -f /tmp/runtime.Dockerfile .

# 3) 只重建后端容器
cd ../.. && docker compose up -d --force-recreate --no-deps backend
```

前端改动同理：本地 `npm run build` 后，用 `nginx:alpine` 基础镜像把 `dist/` 打进去。
等 Docker Hub 恢复（或配好镜像加速器）后，再回到标准的 `docker compose up -d --build`。

## 跑端到端冒烟测试

```bash
# 本机若开了 Windows 系统代理（以前是 192.168.2.72:7897，现已关闭）Python urllib 会把
# localhost 请求也发给代理，结果返回 Express 风格 404（Cannot POST /api/xxx）。
# 现在系统代理是关的，但保留 NO_PROXY 以防哪天又开代理/连热点时踩到同一个坑
NO_PROXY="localhost,127.0.0.1,::1" no_proxy="localhost,127.0.0.1,::1" python scripts/smoke_test.py
NO_PROXY="localhost,127.0.0.1,::1" no_proxy="localhost,127.0.0.1,::1" python scripts/smoke_test_member.py
```

脚本会真的往库里写数据（活动「冒烟测试-校园歌手大赛」+ 素材 + 稿件 + 通知 + 向量切片），
跑完不会自己清理。收尾用清理脚本（默认只预览，加 `--yes` 才删）：

```bash
python scripts/cleanup_smoke_data.py          # 列出将删除的活动与各表行数
python scripts/cleanup_smoke_data.py --yes    # 13 张表 + 上传文件 + Chroma 切片（按活动整体删）
```

清理脚本通过 `docker exec` 操作 `campus-mysql` / `campus-backend` / `campus-ai`，
所以容器必须是起来的状态；执行前 `docker compose ps` 确认 5 个容器都在。


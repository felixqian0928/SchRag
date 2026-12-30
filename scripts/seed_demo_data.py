#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
完整形态（MySQL + Redis + Chroma）下的验收数据灌入脚本。

链路与手工操作完全一致：注册/邀请码入组 → 建活动 → 派工 → 上传草稿
→ AI 识别打标 → 学生确认标签 → 提交审批 → 管理员审批 → 入库并写入向量库
→ RAG 辅助撰稿 → 稿件审核。数据全部通过 REST 接口写入，不直接改库。

素材文件需提前下载到 MEDIA_DIR（默认 ./.seed-media），脚本只负责上传。

用法：
    1) docker compose up -d
    2) python scripts/seed_demo_data.py
    可选：MEDIA_DIR=D:/media python scripts/seed_demo_data.py
"""
import json
import mimetypes
import os
import sys
import urllib.error
import urllib.request
import uuid

API = os.environ.get("API_BASE", "http://localhost:8080/api")
MEDIA_DIR = os.environ.get("MEDIA_DIR", ".seed-media")

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:  # noqa: BLE001
    pass

OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

created = []
warnings = []


def log(message):
    print(message)


def warn(message):
    warnings.append(message)
    print(f"  [WARN] {message}")


def call(method, path, token=None, payload=None):
    headers = {}
    data = None
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(API + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(request, timeout=180) as response:
            return json.loads(response.read())
    except urllib.error.HTTPError as error:
        body = error.read()
        try:
            return json.loads(body)
        except json.JSONDecodeError:
            return {"code": error.code, "message": body.decode("utf-8", "replace")}
    except urllib.error.URLError as error:
        return {"code": -1, "message": f"连不上后端：{error.reason}"}


def upload(path, token, fields, file_path):
    boundary = "----seed" + uuid.uuid4().hex
    body = bytearray()
    for key, value in fields.items():
        body += f"--{boundary}\r\n".encode()
        body += f'Content-Disposition: form-data; name="{key}"\r\n'.encode()
        body += b"Content-Type: text/plain; charset=utf-8\r\n\r\n"
        body += str(value).encode("utf-8") + b"\r\n"
    name = os.path.basename(file_path)
    content_type = mimetypes.guess_type(name)[0] or "application/octet-stream"
    body += f"--{boundary}\r\n".encode()
    body += f'Content-Disposition: form-data; name="file"; filename="{name}"\r\n'.encode()
    body += f"Content-Type: {content_type}\r\n\r\n".encode()
    with open(file_path, "rb") as handle:
        body += handle.read()
    body += b"\r\n"
    body += f"--{boundary}--\r\n".encode()
    request = urllib.request.Request(API + path, data=bytes(body), method="POST", headers={
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Authorization": "Bearer " + token,
    })
    try:
        with OPENER.open(request, timeout=180) as response:
            return json.loads(response.read())
    except urllib.error.HTTPError as error:
        return json.loads(error.read() or b"{}")


def login(username, password="123456"):
    result = call("POST", "/auth/login", payload={"username": username, "password": password})
    token = (result.get("data") or {}).get("token", "")
    if not token:
        raise SystemExit(f"账号 {username} 登录失败：{result.get('message')}")
    return token


def need(result, what):
    if result.get("code") != 0:
        warn(f"{what} 失败：{result.get('message')}")
        return None
    return result.get("data")


def register_student(username, real_name):
    data = need(call("POST", "/auth/register", payload={
        "username": username, "password": "123456", "realName": real_name,
    }), f"注册 {username}")
    return (data or {}).get("id")


def join_organization(token, invite_code, remark):
    return need(call("POST", "/org/apply", token, {"inviteCode": invite_code, "remark": remark}),
                "提交加入申请")


def approve_application(owner, application_id):
    return need(call("POST", f"/org/applications/{application_id}/review", owner,
                     {"result": "APPROVED"}), "审批加入申请")


def save_profile(token, payload):
    return need(call("PUT", "/profile", token, payload), "保存个人档案")


def create_activity(owner, payload):
    data = need(call("POST", "/activities", owner, payload), f"创建活动 {payload['title']}")
    if data:
        created.append(("活动", data.get("id"), payload["title"]))
    return data


def create_node(owner, activity_id, payload):
    data = need(call("POST", f"/activities/{activity_id}/nodes", owner, payload),
                f"创建工作节点 {payload['name']}")
    if data is None:
        return None
    return data


def upload_material(token, node_id, title, description, file_name):
    file_path = os.path.join(MEDIA_DIR, file_name)
    if not os.path.exists(file_path):
        warn(f"素材文件不存在：{file_path}")
        return None
    data = need(upload("/materials", token, {
        "workNodeId": node_id, "title": title, "description": description,
    }, file_path), f"上传素材 {title}")
    if data:
        log(f"  [草稿] #{data['id']} {title}（{data.get('fileType')}, {data.get('fileSize')} 字节）")
    return data


def ai_tag(token, material_id, confirm=3):
    data = need(call("POST", f"/ai/materials/{material_id}/tags", token), "AI 识别打标")
    if not data:
        return []
    tags = data.get("tags") or []
    names = [tag["name"] for tag in tags]
    log(f"  [AI] 模型={data.get('model')} 标签={'、'.join(names) or '无'}")
    notice = data.get("notice")
    if notice:
        log(f"  [AI] 提示：{notice}")
    for name in names[:confirm]:
        call("POST", f"/materials/{material_id}/tags", token, {"tagName": name, "source": "AI"})
    if names:
        log(f"  [确认] 已写入标签：{'、'.join(names[:confirm])}")
    return names


def submit(token, material_id):
    return need(call("POST", f"/materials/{material_id}/submit", token), "提交审批")


def review(admin, material_id, result, reason=None):
    payload = {"result": result}
    if reason:
        payload["reason"] = reason
    return need(call("POST", f"/materials/{material_id}/review", admin, payload), f"审批 {result}")


def main():
    log("== 0. 登录四个演示账号")
    owner = login("owner")
    admin = login("admin")
    student = login("student")
    student2 = login("student2")
    log("  超级管理员 / 管理员 / 学生A / 学生B 登录成功")

    invite = (call("GET", "/org/invite", owner).get("data") or {}).get("inviteCode")
    log(f"  组织邀请码：{invite}")

    log("== 1. 新学生注册 → 邀请码入组 → 审批 → 完善档案")
    new_id = register_student("student3", "刘同学")
    student3 = login("student3") if new_id else None
    if student3:
        application = join_organization(student3, invite, "新闻传播学院大一，想参与视频拍摄与剪辑")
        if application:
            log(f"  已提交加入申请（id={application.get('id')}）")
            approved = approve_application(owner, application.get("id"))
            if approved:
                log("  管理员已同意加入，joinStatus=ACTIVE")
        save_profile(student3, {
            "gender": "FEMALE", "studentNo": "2026030118", "college": "新闻传播学院",
            "specialties": "短视频拍摄,视频剪辑,出镜主持",
            "workIntents": ["视频剪辑", "出镜主持", "活动纪录"],
            "dailyHours": 3, "availableFrom": "2026-12-01", "availableTo": "2026-12-31",
            "workExperience": "高中校园电视台编导，负责校运会纪录短片剪辑",
            "skills": [
                {"name": "视频剪辑", "proficiency": 4},
                {"name": "出镜主持", "proficiency": 3},
                {"name": "文案撰写", "proficiency": 4},
            ],
        })
        log("  档案与技能标签已保存（视频剪辑·熟练、出镜主持·掌握、文案撰写·熟练）")

    log("== 2. 建活动一：校园十佳歌手大赛决赛")
    activity_a = create_activity(owner, {
        "title": "2026 校园十佳歌手大赛决赛",
        "description": "大学生活动中心剧场举行的十佳歌手总决赛，含开场乐队、选手竞演、颁奖三个环节，需要现场摄影、氛围短视频与赛后新闻稿",
        "location": "大学生活动中心剧场",
        "startTime": "2026-12-05 19:00:00",
    })
    a_id = activity_a["id"]
    node_a1 = create_node(owner, a_id, {
        "name": "决赛现场实拍", "type": "ON_SITE", "assigneeId": 3,
        "startTime": "2026-12-05 18:30:00", "endTime": "2026-12-05 22:00:00",
        "remark": "重点拍开场乐队、选手特写与观众席氛围",
    })
    node_a2 = create_node(owner, a_id, {
        "name": "决赛氛围短视频剪辑", "type": "LAYOUT", "assigneeId": 4,
        "startTime": "2026-12-06 09:00:00", "endTime": "2026-12-06 12:00:00",
        "remark": "3 分钟内横版短视频，供公众号与视频号同步发布",
    })
    node_a3 = create_node(owner, a_id, {
        "name": "决赛赛后新闻稿", "type": "WRITING", "assigneeId": 4,
        "startTime": "2026-12-06 14:00:00", "endTime": "2026-12-06 18:00:00",
        "remark": "800 字左右，突出选手故事与现场反响",
    })
    log(f"  活动 id={a_id}，节点：{node_a1['id']} / {node_a2['id']} / {node_a3['id']}")

    log("== 3. 学生A 上传决赛素材（草稿 → AI 打标 → 确认 → 提交）")
    a1_materials = [
        ("主舞台乐队开场演出", "决赛开场乐队的吉他手与贝斯手特写，舞台紫粉色灯光铺满整个画面。素材来源：Burst 免费图库（可商用）", "band-on-stage.jpg"),
        ("决赛现场观众席全景", "剧场内观众席自后排看向舞台，舞台顶光形成放射状光束，观众举手机拍摄。素材来源：Burst 免费图库", "concert-crowd.jpg"),
        ("观众举手机拍摄舞台（现场照）", "观众第一视角举起手机记录舞台演出，用于表现现场热度。素材来源：Burst 免费图库", "audience-members-hold-up-mobile-phones-filming-a-concert.jpg"),
    ]
    approved_a = []
    for title, desc, file_name in a1_materials:
        material = upload_material(student, node_a1["id"], title, desc, file_name)
        if not material:
            continue
        ai_tag(student, material["id"])
        submit(student, material["id"])
        if review(admin, material["id"], "APPROVED"):
            approved_a.append(material["id"])
            log(f"  [入库] #{material['id']} 审批通过，已写入素材库与向量库")

    log("== 4. 学生B 上传决赛氛围视频（留待审批，供验收时点通过）")
    pending_material = upload_material(student2, node_a2["id"],
                                       "现场高潮段落抓拍（待剪辑）",
                                       "观众欢呼跳跃的现场片段，拟作为宣传短视频的高潮镜头。素材来源：Mixkit 免费视频库",
                                       "mixkit-14084.mp4")
    if pending_material:
        ai_tag(student2, pending_material["id"])
        submit(student2, pending_material["id"])
        log(f"  [待审批] #{pending_material['id']} 留在审批中心等您处理")

    log("== 5. 建活动二：第 22 届校园运动会")
    activity_b = create_activity(owner, {
        "title": "第 22 届校园运动会",
        "description": "东区田径场举行的全校运动会，含开幕式、田径预决赛与篮球表演赛，需要赛事纪实摄影与广播稿",
        "location": "东区田径场",
        "startTime": "2026-12-12 08:30:00",
    })
    b_id = activity_b["id"]
    node_b1 = create_node(owner, b_id, {
        "name": "开幕式与田径赛事摄影", "type": "ON_SITE", "assigneeId": 3,
        "startTime": "2026-12-12 08:00:00", "endTime": "2026-12-12 12:00:00",
        "remark": "开幕式方阵 + 100 米预赛 + 篮球表演赛",
    })
    node_b2 = create_node(owner, b_id, {
        "name": "运动会广播稿撰写", "type": "WRITING", "assigneeId": 4,
        "startTime": "2026-12-11 19:00:00", "endTime": "2026-12-11 21:00:00",
        "remark": "开幕式解说词与赛事快讯各一份",
    })
    log(f"  活动 id={b_id}，节点：{node_b1['id']} / {node_b2['id']}")

    log("== 6. 学生A 上传运动会素材（含一条被驳回）")
    b_materials = [
        ("田径检录区运动员系鞋带", "100 米预赛检录区，运动员蹲在跑道上系紧跑鞋，背景是红色跑道与看台。素材来源：Burst 免费图库", "athlete-tying-running-shoes.jpg"),
        ("篮球表演赛赛前准备", "运动员蹲在室外水泥球场中央双手持球，准备上场。素材来源：Burst 免费图库", "basketball-in-hand.jpg"),
    ]
    for title, desc, file_name in b_materials:
        material = upload_material(student, node_b1["id"], title, desc, file_name)
        if not material:
            continue
        ai_tag(student, material["id"])
        submit(student, material["id"])
        if review(admin, material["id"], "APPROVED"):
            log(f"  [入库] #{material['id']} 审批通过")

    rejected_material = upload_material(student, node_b1["id"],
                                       "篮球投篮训练片段",
                                       "球员单独练习投篮的短视频，用于运动会宣传。素材来源：Mixkit 免费视频库",
                                       "mixkit-44448.mp4")
    if rejected_material:
        ai_tag(student, rejected_material["id"])
        submit(student, rejected_material["id"])
        review(admin, rejected_material["id"], "REJECTED", "画面是训练场景，请换成正式比赛的片段并补充拍摄说明")
        log(f"  [已驳回] #{rejected_material['id']} 学生端可演示「改说明后重提」")

    log("== 7. 建活动三：名师讲坛，现场照片入库 + 一条草稿留档")
    activity_c = create_activity(owner, {
        "title": "名师讲坛：短视频时代的校园叙事",
        "description": "图书馆报告厅举行的名师讲坛，主讲短视频叙事结构与校园选题，含现场讨论与提问环节",
        "location": "图书馆报告厅",
        "startTime": "2026-12-18 14:00:00",
    })
    c_id = activity_c["id"]
    node_c1 = create_node(owner, c_id, {
        "name": "讲座记录与摄影", "type": "ON_SITE", "assigneeId": 3,
        "startTime": "2026-12-18 13:30:00", "endTime": "2026-12-18 17:00:00",
        "remark": "主讲人特写 + 现场讨论 + 提问互动",
    })
    node_c2 = create_node(owner, c_id, {
        "name": "讲座纪要整理", "type": "OTHER", "assigneeId": new_id,
        "startTime": "2026-12-18 18:00:00", "endTime": "2026-12-18 21:00:00",
        "remark": "整理成 1500 字纪要，附三张现场照片",
    })
    log(f"  活动 id={c_id}，节点：{node_c1['id']} / {node_c2['id']}（后者派给新入组的 student3）")

    lecture_photo = upload_material(student, node_c1["id"],
                                    "讲座现场分组讨论",
                                    "报告厅内听众围桌讨论，白板上还留着选题清单，桌面有笔记本电脑。素材来源：Burst 免费图库",
                                    "brainstorm-meeting.jpg")
    if lecture_photo:
        ai_tag(student, lecture_photo["id"])
        submit(student, lecture_photo["id"])
        if review(admin, lecture_photo["id"], "APPROVED"):
            log(f"  [入库] #{lecture_photo['id']} 审批通过")

    lecture_video = upload_material(student, node_c1["id"],
                                    "听众举手提问片段（未提交）",
                                    "讲座互动环节听众举手提问的短视频，待补充说明后提交。素材来源：Mixkit 免费视频库",
                                    "mixkit-13192.mp4")
    if lecture_video:
        log(f"  [草稿] #{lecture_video['id']} 保持草稿状态，用于演示「我的提交」页")

    log("== 8. RAG 辅助撰稿：决赛新闻稿（通过）")
    article = need(call("POST", "/articles", student2, {
        "activityId": a_id, "title": "十佳歌手大赛决赛举行", "content": "初稿占位",
    }), "创建稿件")
    if article:
        draft = need(call("POST", "/ai/articles/draft", student2, {
            "activityId": a_id,
            "keywords": "十佳歌手、开场乐队、观众反响、颁奖环节",
            "tone": "正式、简洁、适合校园公众号",
        }), "AI 生成初稿")
        if draft:
            log(f"  [AI] 初稿 {len(draft.get('content') or '')} 字，模型 {draft.get('model')}，"
                f"引用素材 {len(draft.get('referenceMaterialIds') or [])} 份")
            call("PUT", f"/articles/{article['id']}", student2, {
                "title": draft.get("title") or "十佳歌手大赛决赛举行",
                "content": draft.get("content"),
                "changeNote": "采用 AI 初稿",
            })
            call("POST", f"/articles/{article['id']}/submit", student2, {})
            if review_article(admin, article["id"], "APPROVED"):
                log(f"  [稿件通过] #{article['id']}")

    log("== 9. RAG 辅助撰稿：运动会广播稿（留在待审核）")
    article_b = need(call("POST", "/articles", student2, {
        "activityId": b_id, "title": "运动会开幕式解说词（待审）", "content": "初稿占位",
    }), "创建稿件")
    if article_b:
        draft = need(call("POST", "/ai/articles/draft", student2, {
            "activityId": b_id, "keywords": "开幕式、方阵入场、运动员宣誓、看台助威", "tone": "热烈、有画面感",
        }), "AI 生成初稿")
        if draft:
            call("PUT", f"/articles/{article_b['id']}", student2, {
                "title": draft.get("title") or "运动会开幕式解说词",
                "content": draft.get("content"),
                "changeNote": "采用 AI 初稿",
            })
            call("POST", f"/articles/{article_b['id']}/submit", student2, {})
            log(f"  [待审核] #{article_b['id']} 留在稿件审核队列")

    log("== 10. 节点状态推进（保持活动未归档，便于验收）")
    for node_id in (node_a1["id"], node_b1["id"]):
        call("PATCH", f"/nodes/{node_id}/status", admin, {"status": "IN_PROGRESS"})
    log("  现场类节点已置为「进行中」，其余保持「已派工」")

    log("== 11. 汇总校验")
    library = call("GET", "/materials/library", owner).get("data", [])
    pending = call("GET", "/materials/pending", admin).get("data", [])
    article_pending = call("GET", "/articles/pending", admin).get("data", [])
    hits = call("GET", "/ai/search?query=%E5%86%B3%E8%B5%9B%E7%8E%B0%E5%9C%BA", owner).get("data", [])
    log(f"  素材库共 {len(library)} 份：")
    for item in library:
        log(f"    - #{item['id']} {item['title']}（{item.get('fileType')}）")
    log(f"  待审批素材 {len(pending)} 份，待审稿件 {len(article_pending)} 篇")
    log(f"  AI 语义检索「决赛现场」命中 {len(hits)} 条")
    for hit in hits[:3]:
        log(f"    - {hit.get('title')}（相似度 {hit.get('score')}）")

    if warnings:
        log(f"\n共 {len(warnings)} 条告警：")
        for item in warnings:
            log(f"  - {item}")
    else:
        log("\n全部步骤成功，没有告警。")
    return 0 if not warnings else 1


def review_article(admin, article_id, result, reason=None):
    payload = {"result": result}
    if reason:
        payload["reason"] = reason
    return bool(need(call("POST", f"/articles/{article_id}/review", admin, payload), f"稿件审批 {result}"))


if __name__ == "__main__":
    if not os.path.isdir(MEDIA_DIR):
        raise SystemExit(f"素材目录不存在：{MEDIA_DIR}，请先准备素材或设置 MEDIA_DIR")
    sys.exit(main())

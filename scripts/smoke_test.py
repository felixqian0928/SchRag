#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
端到端冒烟测试（纯 Python 实现，避免 Windows 控制台编码问题）

链路：登录 → 建活动 → 派工 → 提交素材 → AI 打标 → 驳回/重提 → 入库
     → 语义检索 → RAG 撰稿/审核 → 自审硬规则 → 通知 → 归档

用法：
    1) 先启动后端（默认 http://localhost:8080）
    2) python scripts/smoke_test.py
"""
import json
import mimetypes
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

API = os.environ.get("API_BASE", "http://localhost:8080/api")

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:  # noqa: BLE001
    pass

passed = 0
failed = 0


def ok(message):
    global passed
    passed += 1
    print(f"  [PASS] {message}")


def bad(message):
    global failed
    failed += 1
    print(f"  [FAIL] {message}")


def check(message, actual, expected):
    if str(actual) == str(expected):
        ok(f"{message} ({actual})")
    else:
        bad(f"{message}：期望 [{expected}]，实际 [{actual}]")


def call(method, path, token=None, payload=None, expect_json=True):
    url = API + path
    data = None
    headers = {}
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            body = response.read()
            return json.loads(body) if expect_json else body
    except urllib.error.HTTPError as error:
        body = error.read()
        if expect_json:
            try:
                return json.loads(body)
            except json.JSONDecodeError:
                return {"code": error.code, "message": body.decode("utf-8", "replace")}
        return {"code": error.code, "message": body.decode("utf-8", "replace")}


def upload(path, token, fields, file_field, file_name, file_bytes):
    boundary = "----smoke" + uuid.uuid4().hex
    body = bytearray()
    for key, value in fields.items():
        body += f"--{boundary}\r\n".encode()
        body += f'Content-Disposition: form-data; name="{key}"\r\n'.encode()
        body += b"Content-Type: text/plain; charset=utf-8\r\n\r\n"
        body += str(value).encode("utf-8") + b"\r\n"
    content_type = mimetypes.guess_type(file_name)[0] or "application/octet-stream"
    body += f"--{boundary}\r\n".encode()
    body += f'Content-Disposition: form-data; name="{file_field}"; filename="{file_name}"\r\n'.encode()
    body += f"Content-Type: {content_type}\r\n\r\n".encode()
    body += file_bytes + b"\r\n"
    body += f"--{boundary}--\r\n".encode()

    request = urllib.request.Request(API + path, data=bytes(body), method="POST", headers={
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Authorization": "Bearer " + token,
    })
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            return json.loads(response.read())
    except urllib.error.HTTPError as error:
        return json.loads(error.read() or b"{}")


def login(username, password):
    result = call("POST", "/auth/login", payload={"username": username, "password": password})
    return result.get("data", {}).get("token", "")


def main():
    print("== 1. 三种角色登录")
    owner = login("owner", "123456")
    admin = login("admin", "123456")
    student = login("student", "123456")
    for name, token in (("超级管理员", owner), ("管理员", admin), ("普通学生", student)):
        ok(f"{name}登录成功") if len(token) > 20 else bad(f"{name}登录失败")

    users = call("GET", "/users", owner).get("data", [])
    student_id = next((user["id"] for user in users if user["username"] == "student"), None)
    check("学生不能查看用户列表", call("GET", "/users", student).get("code"), 403)

    print("== 2. 创建活动与工作节点")
    activity = call("POST", "/activities", owner, {
        "title": "冒烟测试-校园歌手大赛",
        "description": "自动化冒烟测试活动，含舞台表演与颁奖环节",
        "location": "大学生活动中心",
        "startTime": "2025-06-01 19:00:00",
    })
    activity_id = activity.get("data", {}).get("id")
    ok(f"活动创建成功（id={activity_id}）") if activity_id else bad(f"活动创建失败：{activity}")

    node = call("POST", f"/activities/{activity_id}/nodes", owner, {
        "name": "现场实拍", "type": "ON_SITE", "assigneeId": student_id, "remark": "拍摄舞台与颁奖",
    })
    node_id = node.get("data", {}).get("id")
    ok(f"工作节点创建并派工成功（id={node_id}）") if node_id else bad(f"节点创建失败：{node}")
    check("学生不能更新节点状态",
          call("PATCH", f"/nodes/{node_id}/status", student, {"status": "IN_PROGRESS"}).get("code"), 403)

    print("== 3. 学生上传素材（草稿）")
    png = (
        b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR\x00\x00\x00\x01\x00\x00\x00\x01\x08\x06"
        b"\x00\x00\x00\x1f\x15\xc4\x89\x00\x00\x00\rIDATx\xdac\xfc\xcf\xc0\x00\x00\x03"
        b"\x01\x00\x01\x9b_\xa9\x00\x00\x00\x00IEND\xaeB`\x82"
    )
    # 指纹查重是全局的，超级管理员后面要用另一份内容不同的图片，否则会被判重复提交
    owner_png = bytes.fromhex(
        "89504e470d0a1a0a0000000d4948445200000001000000010802000000907753de"
        "0000000c49444154789c63606060000000040001f61738550000000049454e44ae426082"
    )
    submitted = upload("/materials", student, {
        "workNodeId": node_id,
        "title": "舞台表演现场实拍",
        "description": "十佳歌手决赛舞台表演与观众席氛围",
    }, "file", "stage.png", png)
    # 上传接口现在支持一次多文件，返回的是素材列表
    uploaded = submitted.get("data") or []
    material = uploaded[0] if isinstance(uploaded, list) and uploaded else {}
    material_id = material.get("id")
    check("上传后为草稿状态", material.get("status"), "DRAFT")

    library = call("GET", "/materials/library", student).get("data", [])
    check("草稿不进入正式素材库", len([item for item in library if item["id"] == material_id]), 0)
    admin_pending = call("GET", "/materials/pending", admin).get("data", [])
    check("草稿不进入待审批队列", len([item for item in admin_pending if item["id"] == material_id]), 0)

    print("== 4. AI 识别与标签建议")
    suggestion = call("POST", f"/ai/materials/{material_id}/tags", student).get("data", {})
    tags = suggestion.get("tags") or []
    ok(f"AI 给出 {len(tags)} 个标签建议：{'、'.join(tag['name'] for tag in tags)}") if tags else bad("AI 标签建议为空")
    print(f"    识别结果：{suggestion.get('recognition')}")
    print(f"    说明：{suggestion.get('notice')}")
    submitted_review = call("POST", f"/materials/{material_id}/submit", student).get("data", {})
    check("确认标签后提交审批", submitted_review.get("status"), "PENDING")

    print("== 5. 驳回必须填理由")
    no_reason = call("POST", f"/materials/{material_id}/review", admin, {"result": "REJECTED"})
    check("驳回未填理由被拒绝", no_reason.get("code"), 400)

    rejected = call("POST", f"/materials/{material_id}/review", admin,
                    {"result": "REJECTED", "reason": "请补充颁奖环节照片"}).get("data", {})
    check("驳回后状态为 REJECTED", rejected.get("status"), "REJECTED")
    check("驳回理由已记录", rejected.get("lastReviewReason"), "请补充颁奖环节照片")

    print("== 6. 学生重新提交（只填修改说明 / 换文件）")
    note_only = upload(f"/materials/{material_id}/resubmit", student, {
        "description": "十佳歌手决赛舞台表演与观众席氛围",
        "changeNote": "已按意见补充颁奖环节照片说明",
    }, "file", "unused.png", b"")  # 不换文件、说明不变，只填修改说明
    note_data = note_only.get("data", {})
    check("只填修改说明即可重新提交", note_data.get("status"), "PENDING")
    check("重新提交后版本 +1", note_data.get("currentVersion"), 2)

    call("POST", f"/materials/{material_id}/review", admin,
         {"result": "REJECTED", "reason": "说明仍不够具体"})
    no_change = upload(f"/materials/{material_id}/resubmit", student, {
        "description": "十佳歌手决赛舞台表演与观众席氛围",
    }, "file", "unused.png", b"")
    check("未改内容也未填说明不能重提", no_change.get("code"), 400)

    resubmitted = upload(f"/materials/{material_id}/resubmit", student, {
        "description": "十佳歌手决赛舞台表演与观众席氛围，已补充颁奖环节",
        "changeNote": "已补充颁奖环节照片",
    }, "file", "stage.png", png)
    check("换文件并说明后重新提交", resubmitted.get("data", {}).get("status"), "PENDING")
    versions = call("GET", f"/materials/{material_id}/versions", student).get("data", [])
    check("版本链保留三版", len(versions), 3)

    print("== 7. 审批通过、入库与语义检索")
    approved = call("POST", f"/materials/{material_id}/review", admin, {"result": "APPROVED"}).get("data", {})
    check("通过后状态 APPROVED", approved.get("status"), "APPROVED")
    library = call("GET", "/materials/library", student).get("data", [])
    check("审批通过后进入正式素材库", len([item for item in library if item["id"] == material_id]), 1)

    search_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id})
    hits = call("GET", f"/ai/search?{search_query}", student).get("data", [])
    if hits:
        ok(f"语义检索命中 {len(hits)} 条，首条：{hits[0]['title']}（相似度 {hits[0]['score']}）")
    else:
        bad("语义检索无命中")

    # 结构化过滤：活动 / 业务类型 / 素材类型 / 标签 / 时间范围
    image_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id,
                                          "fileType": "IMAGE"})
    image_hits = call("GET", f"/ai/search?{image_query}", student).get("data", [])
    check("按素材类型 IMAGE 过滤后仍命中该图片素材",
          len([h for h in image_hits if h["bizId"] == material_id]), 1)

    doc_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id,
                                        "fileType": "DOC"})
    doc_hits = call("GET", f"/ai/search?{doc_query}", student).get("data", [])
    check("按素材类型 DOC 过滤后不返回图片素材",
          len([h for h in doc_hits if h["bizId"] == material_id]), 0)

    if tags:
        tag_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id,
                                            "tag": tags[0]["name"]})
        tag_hits = call("GET", f"/ai/search?{tag_query}", student).get("data", [])
        check(f"按标签「{tags[0]['name']}」过滤后仍命中该素材",
              len([h for h in tag_hits if h["bizId"] == material_id]), 1)

    future_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id,
                                           "from": "2099-01-01T00:00:00"})
    check("按时间范围过滤（起始时间在未来）无命中",
          len(call("GET", f"/ai/search?{future_query}", student).get("data", [])), 0)

    scope_query = urllib.parse.urlencode({"query": "舞台表演", "activityId": activity_id,
                                          "bizType": "ACTIVITY"})
    scope_hits = call("GET", f"/ai/search?{scope_query}", student).get("data", [])
    check("bizType=ACTIVITY 只返回活动类结果",
          {h["bizType"] for h in scope_hits} - {"ACTIVITY"}, set())

    print("== 8. RAG 辅助撰稿 → 审核")
    article = call("POST", "/articles", student, {
        "activityId": activity_id, "title": "冒烟测试宣传稿", "content": "初稿",
    }).get("data", {})
    article_id = article.get("id")
    draft = call("POST", "/ai/articles/draft", student, {
        "activityId": activity_id, "keywords": "舞台、颁奖、观众反响", "tone": "正式、简洁",
    }).get("data", {})
    content = draft.get("content") or ""
    if len(content) > 100:
        ok(f"RAG 生成初稿 {len(content)} 字（模型 {draft.get('model')}）")
    else:
        bad(f"RAG 初稿生成失败：{draft}")
    references = draft.get("referenceMaterialIds") or []
    ok(f"初稿引用了 {len(references)} 份已入库素材") if references else bad("初稿未引用素材")

    saved = call("PUT", f"/articles/{article_id}", student, {
        "title": draft.get("title") or "冒烟测试宣传稿", "content": content, "changeNote": "AI 初稿保存",
    }).get("data", {})
    check("稿件保存为草稿", saved.get("status"), "DRAFT")
    submitted_article = call("POST", f"/articles/{article_id}/submit", student,
                             {"title": saved.get("title")}).get("data", {})
    check("稿件提交后待审核", submitted_article.get("status"), "PENDING")
    approved_article = call("POST", f"/articles/{article_id}/review", admin, {"result": "APPROVED"}).get("data", {})
    check("稿件审核通过", approved_article.get("status"), "APPROVED")

    article2 = call("POST", "/articles", student, {
        "activityId": activity_id, "title": "稿件重提校验",
        "content": "这是一段足够长的稿件正文，用于验证驳回后的重新提交规则。",
    }).get("data", {})
    call("POST", f"/articles/{article2['id']}/submit", student, {})
    call("POST", f"/articles/{article2['id']}/review", admin, {"result": "REJECTED", "reason": "请补充细节"})
    unchanged = call("POST", f"/articles/{article2['id']}/submit", student, {
        "content": "这是一段足够长的稿件正文，用于验证驳回后的重新提交规则。",
    })
    check("稿件未修改不能直接重提", unchanged.get("code"), 400)
    noted = call("POST", f"/articles/{article2['id']}/submit", student,
                 {"changeNote": "已补充颁奖细节"})
    check("填写修改说明后可重新提交", noted.get("data", {}).get("status"), "PENDING")
    call("POST", f"/articles/{article2['id']}/review", admin, {"result": "APPROVED"})

    print("== 9. 权限硬规则：管理员不能审批超级管理员提交的素材")
    owner_node = call("POST", f"/activities/{activity_id}/nodes", owner, {
        "name": "超级管理员自审节点", "type": "WRITING", "assigneeId": 1,
    }).get("data", {})
    owner_uploaded = upload("/materials", owner, {
        "workNodeId": owner_node.get("id"),
        "title": "超级管理员提交的素材",
        "description": "用于验证管理员无权审批",
    }, "file", "owner.png", owner_png).get("data") or []
    owner_material = owner_uploaded[0] if owner_uploaded else {}
    call("POST", f"/materials/{owner_material.get('id')}/submit", owner)
    admin_pending = call("GET", "/materials/pending", admin).get("data", [])
    check("管理员待审列表不含超级管理员素材",
          len([item for item in admin_pending if item["id"] == owner_material.get("id")]), 0)
    owner_pending = call("GET", "/materials/pending", owner).get("data", [])
    check("超级管理员待审列表含自己的素材",
          len([item for item in owner_pending if item["id"] == owner_material.get("id")]), 1)
    forbidden = call("POST", f"/materials/{owner_material.get('id')}/review", admin, {"result": "APPROVED"})
    check("管理员审批超级管理员素材被拒绝", forbidden.get("code"), 403)
    self_review = call("POST", f"/materials/{owner_material.get('id')}/review", owner,
                       {"result": "APPROVED"}).get("data", {})
    check("超级管理员自审通过", self_review.get("status"), "APPROVED")
    check("自审已打标", self_review.get("selfReviewed"), True)

    print("== 10. 通知与归档")
    notifications = call("GET", "/notifications", student).get("data", [])
    ok(f"学生收到 {len(notifications)} 条通知（含审批结果）") if notifications else bad("通知未生成")
    unread = call("GET", "/notifications/unread-count", admin).get("data", {}).get("count")
    ok(f"管理员未读角标 = {unread}") if unread is not None else bad("未读角标接口异常")

    early_archive = call("POST", f"/activities/{activity_id}/archive", owner)
    check("节点未完成不能归档", early_archive.get("code"), 400)
    for node_to_finish in (node_id, owner_node.get("id")):
        call("PATCH", f"/nodes/{node_to_finish}/status", admin, {"status": "DONE"})
    archived = call("POST", f"/activities/{activity_id}/archive", owner)
    archived_data = archived.get("data") or {}
    if archived_data.get("status") == "ARCHIVED":
        ok("节点全部完成后活动归档成功")
    else:
        bad(f"活动归档失败：{archived.get('message')}")

    print("== 11. 归档后禁止新增内容")
    blocked = call("POST", f"/activities/{activity_id}/nodes", owner, {
        "name": "归档后节点", "type": "OTHER", "assigneeId": student_id,
    })
    check("归档活动禁止新增节点", blocked.get("code"), 400)

    print("== 12. AI 留痕（可追溯）")
    logs = call("GET", f"/ai/tasks?materialId={material_id}", admin).get("data", [])
    ok(f"AI 调用留痕 {len(logs)} 条，模型 {logs[0]['modelName']}") if logs else bad("AI 留痕为空")

    print()
    print(f"================ 冒烟测试结果：PASS={passed} FAIL={failed} ================")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())

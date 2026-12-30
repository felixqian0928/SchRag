# -*- coding: utf-8 -*-
"""
成员与指派链路冒烟测试：注册填资料+头像 → 邀请码入组 → 通知审批 → 个人档案/标签
→ 活动节点指派 → 空闲/忙碌识别 → 冲突二次确认 → 工作队伍 → AI 指派分析

用法：先启动后端（默认 http://localhost:8080），再执行 python scripts/smoke_test_member.py
"""
import json
import os
import sys
import urllib.error
import urllib.request
import uuid

API = "http://localhost:8080/api"
try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:  # noqa: BLE001
    pass

# 本机开着系统代理时，urllib 会把 localhost 也走代理，这里显式绕过
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
passed = 0
failed = 0


def ok(msg):
    global passed
    passed += 1
    print("  [PASS] " + msg)


def bad(msg):
    global failed
    failed += 1
    print("  [FAIL] " + msg)


def check(msg, actual, expected):
    if str(actual) == str(expected):
        ok(f"{msg} ({actual})")
    else:
        bad(f"{msg}: 期望 [{expected}] 实际 [{actual}]")


def call(method, path, token=None, payload=None, raw=False):
    data = None
    headers = {}
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json; charset=utf-8"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(API + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=60) as resp:
            body = resp.read()
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as err:
        body = err.read()
        try:
            return json.loads(body)
        except Exception:
            return {"code": err.code, "message": body.decode("utf-8", "replace")}


def multipart_register(fields, file_field, file_name, file_bytes, mime):
    boundary = "----campus" + uuid.uuid4().hex
    lines = []
    for key, value in fields.items():
        lines.append(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{key}\"\r\n\r\n{value}\r\n")
    head = "".join(lines).encode("utf-8")
    tail = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{file_field}\"; filename=\"{file_name}\"\r\n"
            f"Content-Type: {mime}\r\n\r\n").encode("utf-8")
    body = head + tail + file_bytes + f"\r\n--{boundary}--\r\n".encode("utf-8")
    req = urllib.request.Request(API + "/auth/register", data=body, method="POST",
                                 headers={"Content-Type": "multipart/form-data; boundary=" + boundary})
    try:
        with OPENER.open(req, timeout=60) as resp:
            return json.loads(resp.read())
    except urllib.error.HTTPError as err:
        return json.loads(err.read())


def login(username, password="123456"):
    res = call("POST", "/auth/login", payload={"username": username, "password": password})
    return res["data"]["token"], res["data"]["user"]


PNG = bytes.fromhex(
    "89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c489"
    "0000000d4944415478da63f8ffff3f0005fe02fea6a2d3a30000000049454e44ae426082"
)

suffix = uuid.uuid4().hex[:6]
username = "stu_" + suffix

print("== 1. 注册填资料 + 头像 ==")
reg = multipart_register({
    "username": username, "password": "123456", "realName": "测试同学" + suffix,
    "gender": "MALE", "studentNo": "2025" + suffix, "college": "新闻传播学院",
    "major": "新闻学", "className": "新闻2501"
}, "avatar", "a.png", PNG, "image/png")
check("注册成功", reg.get("code"), 0)
user = reg.get("data") or {}
check("注册后为待加入组织", user.get("joinStatus"), "PENDING")
check("头像已保存", bool(user.get("avatarPath")), True)

print("== 2. 未入组时业务接口被拦截 ==")
token, me = login(username)
check("登录成功", bool(token), True)
blocked = call("GET", "/activities", token)
check("未入组访问活动被拦截", blocked.get("code"), 403)

print("== 3. 邀请码加入组织 ==")
owner_token, _ = login("owner")
invite = call("GET", "/org/invite", owner_token)
check("超级管理员可查看邀请码", invite.get("data", {}).get("inviteCode"), "CAMPUS2025")
student_view = call("GET", "/org/invite", token)
check("学生不能查看邀请码", student_view.get("code"), 403)
wrong = call("POST", "/org/apply", token, {"inviteCode": "WRONGCODE"})
check("错误邀请码被拒绝", wrong.get("code"), 400)
applied = call("POST", "/org/apply", token, {"inviteCode": "CAMPUS2025", "remark": "想参与摄影"})
check("申请提交成功", applied.get("data", {}).get("status"), "PENDING")
app_id = applied.get("data", {}).get("id")
dup = call("POST", "/org/apply", token, {"inviteCode": "CAMPUS2025"})
check("重复申请被拒绝", dup.get("code"), 400)

print("== 4. 老师收到通知并审批 ==")
applications = call("GET", "/org/applications?status=PENDING", owner_token)
check("待审申请可见", any(item["id"] == app_id for item in applications.get("data", [])), True)
notifications = call("GET", "/notifications?unreadOnly=true", owner_token)
check("通知中心出现加入申请", any(n["type"] == "JOIN_APPLIED" for n in notifications.get("data", [])), True)
reviewed = call("POST", f"/org/applications/{app_id}/review", owner_token, {"result": "APPROVED"})
check("审批通过", reviewed.get("data", {}).get("status"), "APPROVED")
token, me = login(username)
check("学生变为已加入", me.get("joinStatus"), "ACTIVE")
check("档案尚未完善", me.get("profileCompleted"), False)

print("== 5. 档案填写与标签提炼 ==")
profile = call("PUT", "/profile", token, {
    "gender": "MALE", "studentNo": "2025" + suffix, "college": "新闻传播学院",
    "specialties": "舞台摄影,海报设计",
    "workIntents": ["摄影", "新闻写作"],
    "dailyHours": 3,
    "availableFrom": "2026-01-01", "availableTo": "2026-06-30",
    "workExperience": "校运会摄影、迎新晚会新闻稿",
    "skills": [{"name": "摄影", "proficiency": 5}, {"name": "新闻写作", "proficiency": 3}]
})
check("档案保存成功", profile.get("code"), 0)
check("档案已完善", profile.get("data", {}).get("profileCompleted"), True)
tags = profile.get("data", {}).get("tags", [])
check("技能标签提炼", "摄影·精通" in tags, True)
check("意向标签提炼", "意向·新闻写作" in tags, True)
members = call("GET", "/profile/members", owner_token)
check("老师能在成员列表看到档案", any(m["userId"] == me["id"] for m in members.get("data", [])), True)

print("== 6. 活动/节点指派与 AI 分析 ==")
created = call("POST", "/activities", owner_token, {
    "title": "测试活动" + suffix, "description": "校园歌手大赛决赛，需要现场摄影与新闻写作",
    "startTime": "2026-03-01 19:00:00", "location": "大礼堂"
})
activity_id = created.get("data", {}).get("id")
check("活动创建成功", bool(activity_id), True)
node1 = call("POST", f"/activities/{activity_id}/nodes", owner_token, {
    "name": "现场实拍", "type": "ON_SITE", "assigneeId": me["id"],
    "startTime": "2026-03-01 18:00:00", "endTime": "2026-03-01 22:00:00", "remark": "拍摄舞台与颁奖"
})
node1_id = node1.get("data", {}).get("id")
check("节点创建成功", bool(node1_id), True)
check("工作队伍含主负责人", len(node1.get("data", {}).get("workers", [])), 1)

plan = call("GET", f"/nodes/{node1_id}/candidates", owner_token)
plan_data = plan.get("data", {})
check("AI/规则分析返回", bool(plan_data.get("analysis")), True)
candidates = plan_data.get("candidates", [])
target = next((c for c in candidates if c["userId"] == me["id"]), None)
check("候选人含新学生", target is not None, True)
if target:
    check("新学生为空闲", target["availability"], "IDLE")
    check("候选人带档案标签", "摄影·精通" in target["tags"], True)
    check("可工作组排在前面", candidates[0]["availability"], "IDLE")
    check("有 AI 推荐标记", any(c["recommended"] for c in candidates), True)
check("分析来源有提示", bool(plan_data.get("notice")), True)

print("== 7. 忙碌识别与二次确认 ==")
_, demo_student = login("student")
node2 = call("POST", f"/activities/{activity_id}/nodes", owner_token, {
    "name": "同期宣传", "type": "PRE_PROMOTION", "assigneeId": demo_student["id"],
    "startTime": "2026-03-01 19:00:00", "endTime": "2026-03-01 20:00:00", "remark": "同步发推文"
})
node2_id = node2.get("data", {}).get("id")
plan2 = call("GET", f"/nodes/{node2_id}/candidates?start=2026-03-01%2018:30:00&end=2026-03-01%2021:00:00", owner_token)
target2 = next((c for c in plan2.get("data", {}).get("candidates", []) if c["userId"] == me["id"]), None)
check("重叠时间段识别为忙碌", target2["availability"] if target2 else None, "BUSY")
check("忙碌原因带节点名", bool(target2 and target2["conflictNodes"]), True)
no_force = call("POST", f"/nodes/{node2_id}/workers", owner_token, {"userId": me["id"]})
check("未确认时拒绝指派", no_force.get("code"), 409)
forced = call("POST", f"/nodes/{node2_id}/workers", owner_token, {
    "userId": me["id"], "force": True,
    "startTime": "2026-03-01 18:30:00", "endTime": "2026-03-01 21:00:00"
})
check("确认后可指派", forced.get("code"), 0)
workers = call("GET", f"/nodes/{node2_id}/workers", owner_token)
check("工作队伍两人", len(workers.get("data", [])), 2)
check("冲突指派被标记", any(w["forceAssigned"] for w in workers.get("data", [])), True)

print("== 8. 工作状态切换 ==")
off = call("PATCH", "/profile/work-status", token, {"workStatus": "OFF"})
check("学生可切换为不工作", off.get("data", {}).get("workStatus"), "OFF")
plan3 = call("GET", f"/nodes/{node2_id}/candidates", owner_token)
off_candidate = next((c for c in plan3.get("data", {}).get("candidates", []) if c["userId"] == me["id"]), None)
check("不工作时显示灰色状态", off_candidate["availability"] if off_candidate else None, "OFF")
on = call("PATCH", "/profile/work-status", token, {"workStatus": "WORKING"})
check("可切回工作", on.get("data", {}).get("workStatus"), "WORKING")

print("== 9. 拒绝加入需要理由 ==")
name2 = "stu2_" + suffix
multipart_register({"username": name2, "password": "123456", "realName": "测试二号",
                    "gender": "FEMALE", "studentNo": "3025" + suffix, "college": "数字媒体学院",
                    "major": "数字媒体艺术", "className": "数媒2501"},
                   "avatar", "b.png", PNG, "image/png")
token2, _ = login(name2)
app2 = call("POST", "/org/apply", token2, {"inviteCode": "CAMPUS2025"})
app2_id = app2.get("data", {}).get("id")
no_reason = call("POST", f"/org/applications/{app2_id}/review", owner_token, {"result": "REJECTED"})
check("拒绝未填理由被拦截", no_reason.get("code"), 400)
with_reason = call("POST", f"/org/applications/{app2_id}/review", owner_token,
                   {"result": "REJECTED", "reason": "名额已满"})
check("填写理由后可拒绝", with_reason.get("data", {}).get("status"), "REJECTED")
token2, me2 = login(name2)
check("被拒后仍可用邀请码重新申请", me2.get("joinStatus"), "REJECTED")

print(f"\nPASS={passed} FAIL={failed}")
sys.exit(0 if failed == 0 else 1)

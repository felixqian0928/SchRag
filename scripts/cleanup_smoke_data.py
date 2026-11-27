#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
清理冒烟测试数据：按活动标题匹配，一次删干净相关业务表 + 上传文件 + 向量切片。

冒烟脚本（scripts/smoke_test.py）会往库里写「冒烟测试-校园歌手大赛」及其素材、稿件、
通知、版本、向量片段，跑完不会自清理。本脚本按下面的关系图从下往上删：

    activity ─┬─ work_node ── node_worker
              ├─ material ── material_version / material_review / material_tag / ai_task_log
              ├─ article  ── article_version / article_review
              ├─ notification（按 biz_type + biz_id 关联素材/稿件/节点/活动）
              └─ embedding_chunk（向量表；Chroma 里的切片按活动整体删，见 --skip-chroma）

用法：
    python scripts/cleanup_smoke_data.py                 # 只预览：列出将删除的活动与行数，不动数据
    python scripts/cleanup_smoke_data.py --yes           # 真正执行
    python scripts/cleanup_smoke_data.py --yes --skip-files
    python scripts/cleanup_smoke_data.py --yes --skip-chroma
    python scripts/cleanup_smoke_data.py --yes --title "测试活动%"   # 清 smoke_test_member.py 建的活动

注意：smoke_test_member.py 还会新建学生账号（test2026…）与档案，这里不处理，需要时手工删。

约定：MySQL、后端、RAG 都跑在 docker compose 里，脚本用 docker exec 执行；
SQL 通过 stdin 以 UTF-8 传给 mysql，避免 Git Bash 的 GBK 控制台把中文变成问号。
"""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys

MYSQL_CONTAINER = os.environ.get("MYSQL_CONTAINER", "campus-mysql")
MYSQL_USER = os.environ.get("MYSQL_USER", "root")
MYSQL_PASSWORD = os.environ.get("MYSQL_PASSWORD", "123456")
MYSQL_DB = os.environ.get("MYSQL_DB", "campus_media")
BACKEND_CONTAINER = os.environ.get("BACKEND_CONTAINER", "campus-backend")
AI_CONTAINER = os.environ.get("AI_CONTAINER", "campus-ai")
UPLOAD_ROOT = os.environ.get("UPLOAD_ROOT", "/app/data/uploads")
RAG_DELETE_ACTIVITY_URL = os.environ.get("RAG_DELETE_ACTIVITY_URL",
                                          "http://127.0.0.1:8000/index/delete-activity")

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:  # noqa: BLE001
    pass


def _mysql_cmd() -> list[str]:
    return [
        "docker", "exec", "-i", MYSQL_CONTAINER,
        "mysql", f"-u{MYSQL_USER}", f"-p{MYSQL_PASSWORD}", MYSQL_DB,
        "-N", "-B", "--default-character-set=utf8mb4",
    ]


def query(sql: str) -> list[list[str]]:
    result = subprocess.run(_mysql_cmd(), input=sql.encode("utf-8"),
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode != 0:
        raise SystemExit(f"查询失败：{result.stderr.decode('utf-8', 'replace')}")
    text = result.stdout.decode("utf-8", "replace")
    return [line.split("\t") for line in text.splitlines() if line.strip()]


def query_ids(sql: str) -> list[int]:
    return [int(row[0]) for row in query(sql)]


def execute(sql: str) -> None:
    result = subprocess.run(_mysql_cmd(), input=sql.encode("utf-8"),
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode != 0:
        raise SystemExit(f"执行失败：{result.stderr.decode('utf-8', 'replace')}")


def in_list(ids: list[int]) -> str:
    return ",".join(str(item) for item in ids)


def find_activities(patterns: list[str]) -> list[tuple[int, str]]:
    condition = " OR ".join(f"title LIKE '{pattern}'" for pattern in patterns)
    rows = query(f"SELECT id, title FROM activity WHERE {condition} ORDER BY id")
    return [(int(row[0]), row[1]) for row in rows]


def delete_statements(activity_ids: list[int]) -> list[tuple[str, str]]:
    """按表之间没有外键的顺序生成删除语句，返回 (注释, SQL) 列表。"""
    activities = in_list(activity_ids)
    nodes = query_ids(f"SELECT id FROM work_node WHERE activity_id IN ({activities})")
    materials = query_ids(f"SELECT id FROM material WHERE activity_id IN ({activities})")
    articles = query_ids(f"SELECT id FROM article WHERE activity_id IN ({activities})")

    statements: list[tuple[str, str]] = []
    if nodes:
        node_ids = in_list(nodes)
        statements.append(("node_worker",
                           f"DELETE FROM node_worker WHERE node_id IN ({node_ids})"))
    if materials:
        material_ids = in_list(materials)
        statements.extend([
            ("material_review",
             f"DELETE FROM material_review WHERE material_id IN ({material_ids})"),
            ("material_tag",
             f"DELETE FROM material_tag WHERE material_id IN ({material_ids})"),
            ("material_version",
             f"DELETE FROM material_version WHERE material_id IN ({material_ids})"),
            ("ai_task_log",
             f"DELETE FROM ai_task_log WHERE material_id IN ({material_ids})"),
        ])
    if articles:
        article_ids = in_list(articles)
        statements.extend([
            ("article_review",
             f"DELETE FROM article_review WHERE article_id IN ({article_ids})"),
            ("article_version",
             f"DELETE FROM article_version WHERE article_id IN ({article_ids})"),
        ])

    # 通知、向量切片按 biz_type + biz_id 关联，所以放在各类 id 都算出来之后
    notification_parts = [f"(biz_type = 'ACTIVITY' AND biz_id IN ({activities}))"]
    if nodes:
        notification_parts.append(f"(biz_type = 'NODE' AND biz_id IN ({in_list(nodes)}))")
    if materials:
        notification_parts.append(f"(biz_type = 'MATERIAL' AND biz_id IN ({in_list(materials)}))")
    if articles:
        notification_parts.append(f"(biz_type = 'ARTICLE' AND biz_id IN ({in_list(articles)}))")
    statements.append(("notification", "DELETE FROM notification WHERE " + " OR ".join(notification_parts)))
    statements.append(("embedding_chunk",
                       f"DELETE FROM embedding_chunk WHERE activity_id IN ({activities})"))

    # 子表删完再删主表
    if materials:
        statements.append(("material", f"DELETE FROM material WHERE id IN ({in_list(materials)})"))
    if articles:
        statements.append(("article", f"DELETE FROM article WHERE id IN ({in_list(articles)})"))
    if nodes:
        statements.append(("work_node", f"DELETE FROM work_node WHERE id IN ({in_list(nodes)})"))
    statements.append(("activity", f"DELETE FROM activity WHERE id IN ({activities})"))
    return statements


def upload_paths(activity_ids: list[int]) -> list[str]:
    activities = in_list(activity_ids)
    materials = query_ids(f"SELECT id FROM material WHERE activity_id IN ({activities})")
    paths: list[str] = []
    for sql in (f"SELECT file_path FROM material WHERE activity_id IN ({activities})",
                f"SELECT file_path FROM material_version WHERE material_id IN ({in_list(materials)})"
                if materials else ""):
        if not sql:
            continue
        for row in query(sql):
            if row and row[0] and row[0] not in paths:
                paths.append(row[0])
    return paths


def delete_upload_files(paths: list[str]) -> None:
    if not paths:
        return
    targets = [f"{UPLOAD_ROOT}/{path}" for path in paths]
    result = subprocess.run(["docker", "exec", BACKEND_CONTAINER, "rm", "-f", *targets],
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode != 0:
        print(f"  删除上传文件失败：{result.stderr.decode('utf-8', 'replace').strip()}")
    else:
        print(f"  已删除 {len(targets)} 个上传文件")


VECTOR_DELETE_SNIPPET = """
import json, sys, urllib.request
ids = json.load(sys.stdin)
removed = 0
for activity_id in ids:
    body = json.dumps({"activityId": int(activity_id)}).encode()
    request = urllib.request.Request(URL, data=body,
                                     headers={"Content-Type": "application/json"}, method="POST")
    removed += json.loads(urllib.request.urlopen(request, timeout=15).read()).get("deleted", 0)
print(removed)
""".strip()


def delete_vectors(activity_ids: list[int]) -> None:
    """按活动整体删 Chroma 切片；用活动维度删，连之前手工删库留下的残留也能一起清掉。"""
    if not activity_ids:
        return
    snippet = VECTOR_DELETE_SNIPPET.replace("URL", repr(RAG_DELETE_ACTIVITY_URL))
    result = subprocess.run(
        ["docker", "exec", "-i", AI_CONTAINER, "python", "-c", snippet],
        input=json.dumps(activity_ids).encode("utf-8"),
        stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode != 0:
        print(f"  Chroma 切片删除失败（不影响主流程，可跳过）："
              f"{result.stderr.decode('utf-8', 'replace').strip()[:200]}")
    else:
        print(f"  已从 Chroma 删除 {result.stdout.decode('utf-8', 'replace').strip()} 个切片")


def main() -> int:
    parser = argparse.ArgumentParser(description="清理冒烟测试产生的活动、素材、稿件与上传文件")
    parser.add_argument("--title", action="append", default=None,
                        help="活动标题匹配模式（LIKE），可重复；默认 冒烟测试%%。"
                             "smoke_test_member.py 建的是「测试活动xxx」，需要 --title \"测试活动%%\"")
    parser.add_argument("--yes", action="store_true", help="真正执行删除；不加只预览")
    parser.add_argument("--skip-files", action="store_true", help="不删后端容器里的上传文件")
    parser.add_argument("--skip-chroma", action="store_true", help="不删 Chroma 里的向量切片")
    args = parser.parse_args()

    patterns = args.title or ["冒烟测试%"]
    activities = find_activities(patterns)
    if not activities:
        print(f"没有标题匹配「{'、'.join(patterns)}」的活动，无需清理")
        return 0

    print("匹配到的活动：")
    for activity_id, title in activities:
        print(f"  #{activity_id}  {title}")

    activity_ids = [activity_id for activity_id, _ in activities]
    statements = delete_statements(activity_ids)
    paths = upload_paths(activity_ids)

    print("将删除的记录数：")
    for table, sql in statements:
        table_name = sql.split("FROM ")[1].split(" ")[0]
        count_sql = sql.replace("DELETE FROM", "SELECT COUNT(*) FROM", 1)
        rows = query(count_sql)
        print(f"  {table_name:<18}{rows[0][0] if rows else 0}")
    print(f"  {'上传文件':<16}{len(paths)}")
    print(f"  {'Chroma 按活动整体删':<16}{len(activity_ids)} 个活动")

    if not args.yes:
        print("\n预览模式，未删除任何数据。确认无误后加 --yes 执行。")
        return 0

    sql = "START TRANSACTION;\n" + ";\n".join(statement for _, statement in statements) + ";\nCOMMIT;"
    execute(sql)
    print("\n数据库记录已删除")
    if not args.skip_files:
        delete_upload_files(paths)
    if not args.skip_chroma:
        delete_vectors(activity_ids)

    remaining = query(f"SELECT COUNT(*) FROM activity WHERE id IN ({in_list(activity_ids)})")
    print(f"复查：活动表剩余匹配行数 {remaining[0][0] if remaining else '?'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

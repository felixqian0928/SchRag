"""
校园媒体智慧协作系统 —— RAG 检索微服务

职责：把素材/稿件/活动文本切分、向量化后写入 Chroma，并提供语义检索。
技术栈对齐题设：FastAPI + LangChain（切分 / VectorStore / Embeddings 抽象）+ Chroma 向量库。

向量化默认走本地哈希向量，保证离线可跑；配置 AI_EMBED_API_KEY 后
自动切换到 OpenAI 兼容的 embedding 接口（如 text-embedding-v3）。
"""

from __future__ import annotations

import hashlib
import logging
import math
import os
import re
from contextlib import asynccontextmanager
from typing import Any

import chromadb
import httpx
import numpy as np
from fastapi import FastAPI, HTTPException
from langchain_chroma import Chroma
from langchain_core.documents import Document
from langchain_core.embeddings import Embeddings
from langchain_text_splitters import RecursiveCharacterTextSplitter
from pydantic import BaseModel, Field

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger("rag-service")

CHROMA_DIR = os.getenv("CHROMA_DIR", os.path.join(os.path.dirname(__file__), "data", "chroma"))
COLLECTION = os.getenv("CHROMA_COLLECTION", "campus_media")
CHUNK_SIZE = int(os.getenv("CHUNK_SIZE", "400"))
CHUNK_OVERLAP = int(os.getenv("CHUNK_OVERLAP", "60"))
EMBED_DIM = int(os.getenv("EMBED_DIM", "512"))
EMBED_BASE_URL = os.getenv("AI_EMBED_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode/v1")
EMBED_API_KEY = os.getenv("AI_EMBED_API_KEY", "")
EMBED_MODEL = os.getenv("AI_EMBED_MODEL", "text-embedding-v3")


class HashEmbeddings(Embeddings):
    """离线可用的确定性向量：中文字符二元组 + 英文单词，带符号哈希后 L2 归一化。

    它不追求语义精度，只保证"没有 Key 也能完整体现 RAG 链路"。
    """

    def __init__(self, dim: int = EMBED_DIM) -> None:
        self.dim = dim

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return [self._embed(text) for text in texts]

    def embed_query(self, text: str) -> list[float]:
        return self._embed(text)

    def _embed(self, text: str) -> list[float]:
        vector = np.zeros(self.dim, dtype=np.float64)
        for token in self._tokens(text):
            digest = hashlib.sha1(token.encode("utf-8")).digest()
            index = int.from_bytes(digest[:4], "little") % self.dim
            sign = 1.0 if digest[4] % 2 == 0 else -1.0
            vector[index] += sign
        norm = float(np.linalg.norm(vector))
        if norm > 0:
            vector /= norm
        return vector.tolist()

    @staticmethod
    def _tokens(text: str) -> list[str]:
        if not text:
            return []
        lowered = text.lower()
        tokens: list[str] = re.findall(r"[a-z0-9]+", lowered)
        cjk = re.findall(r"[\u4e00-\u9fff]", lowered)
        tokens.extend(cjk)
        tokens.extend(a + b for a, b in zip(cjk, cjk[1:]))
        return tokens


class RemoteEmbeddings(Embeddings):
    """OpenAI 兼容 embedding 接口；调用失败时自动退回本地哈希向量。"""

    def __init__(self) -> None:
        self.fallback = HashEmbeddings()
        self.url = EMBED_BASE_URL.rstrip("/") + "/embeddings"

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return self._embed(texts)

    def embed_query(self, text: str) -> list[float]:
        return self._embed([text])[0]

    def _embed(self, texts: list[str]) -> list[list[float]]:
        try:
            with httpx.Client(timeout=30) as client:
                response = client.post(
                    self.url,
                    headers={"Authorization": f"Bearer {EMBED_API_KEY}"},
                    json={"model": EMBED_MODEL, "input": texts},
                )
                response.raise_for_status()
                data = response.json()["data"]
                vectors = [item["embedding"] for item in sorted(data, key=lambda x: x["index"])]
                if len(vectors) == len(texts):
                    return vectors
                raise ValueError("embedding 返回条数不匹配")
        except Exception as exc:  # noqa: BLE001 - 任何异常都要保证检索可用
            log.warning("远程 embedding 失败，回退本地哈希向量：%s", exc)
            return self.fallback.embed_documents(texts)


def build_embeddings() -> tuple[Embeddings, str]:
    if EMBED_API_KEY:
        log.info("向量化使用远程模型 %s", EMBED_MODEL)
        return RemoteEmbeddings(), f"remote:{EMBED_MODEL}"
    log.info("向量化使用本地哈希向量（未配置 AI_EMBED_API_KEY）")
    return HashEmbeddings(), "local-hash"


class Store:
    """Chroma 向量库包装：LangChain 的 VectorStore 负责检索，原生 client 负责按业务 ID 删除。"""

    def __init__(self) -> None:
        os.makedirs(CHROMA_DIR, exist_ok=True)
        self.embeddings, self.embedding_name = build_embeddings()
        self.client = chromadb.PersistentClient(path=CHROMA_DIR)
        self.collection = self.client.get_or_create_collection(
            name=COLLECTION, metadata={"hnsw:space": "cosine"}
        )
        self.store = Chroma(
            client=self.client,
            collection_name=COLLECTION,
            embedding_function=self.embeddings,
        )
        self.splitter = RecursiveCharacterTextSplitter(
            chunk_size=CHUNK_SIZE,
            chunk_overlap=CHUNK_OVERLAP,
            separators=["\n\n", "\n", "。", "；", "，", " ", ""],
        )

    def upsert(self, biz_type: str, biz_id: int, activity_id: int | None, content: str) -> int:
        self.delete(biz_type, biz_id)
        chunks = [chunk.strip() for chunk in self.splitter.split_text(content or "") if chunk.strip()]
        if not chunks:
            return 0
        documents = [
            Document(
                page_content=chunk,
                metadata={
                    "biz_type": biz_type,
                    "biz_id": int(biz_id),
                    "activity_id": int(activity_id or 0),
                    "chunk_index": index,
                },
            )
            for index, chunk in enumerate(chunks)
        ]
        self.store.add_documents(documents)
        return len(documents)

    def delete(self, biz_type: str, biz_id: int) -> None:
        self.collection.delete(where={"$and": [{"biz_type": biz_type}, {"biz_id": int(biz_id)}]})

    def delete_by_activity(self, activity_id: int) -> int:
        """按活动整体删除切片：清理脚本用，能连已从数据库删掉的历史残留一起清掉。"""
        before = self.collection.count()
        self.collection.delete(where={"activity_id": int(activity_id)})
        return before - self.collection.count()

    def search(self, query: str, activity_id: int | None, biz_type: str | None, top_k: int) -> list[dict[str, Any]]:
        if not query.strip() or self.collection.count() == 0:
            return []
        clauses = []
        if activity_id:
            clauses.append({"activity_id": int(activity_id)})
        if biz_type:
            clauses.append({"biz_type": biz_type})
        where = None
        if len(clauses) == 1:
            where = clauses[0]
        elif clauses:
            where = {"$and": clauses}
        results = self.store.similarity_search_with_score(query, k=max(1, top_k), filter=where)
        hits: list[dict[str, Any]] = []
        seen: set[tuple[str, int]] = set()
        for document, distance in results:
            biz_type = document.metadata.get("biz_type", "")
            biz_id = int(document.metadata.get("biz_id", 0))
            key = (biz_type, biz_id)
            score = round(max(0.0, 1.0 - float(distance)), 4)
            if key in seen:
                continue
            seen.add(key)
            hits.append(
                {
                    "bizType": biz_type,
                    "bizId": biz_id,
                    "activityId": int(document.metadata.get("activity_id", 0)),
                    "content": document.page_content,
                    "score": score,
                }
            )
        return hits


class UpsertRequest(BaseModel):
    bizType: str = Field(..., alias="bizType")
    bizId: int
    activityId: int | None = None
    content: str = ""

    model_config = {"populate_by_name": True}


class DeleteRequest(BaseModel):
    bizType: str
    bizId: int


class DeleteActivityRequest(BaseModel):
    activityId: int


class SearchRequest(BaseModel):
    query: str = ""
    activityId: int | None = None
    bizType: str | None = None
    topK: int = 6


store: Store | None = None


@asynccontextmanager
async def lifespan(_: FastAPI):
    global store
    store = Store()
    log.info("Chroma 就绪，目录=%s，已有切片=%s", CHROMA_DIR, store.collection.count())
    yield


app = FastAPI(title="Campus Media RAG Service", version="1.0.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict[str, Any]:
    assert store is not None
    return {
        "status": "ok",
        "vectorCount": store.collection.count(),
        "embedding": store.embedding_name,
        "collection": COLLECTION,
        "chunkSize": CHUNK_SIZE,
    }


@app.post("/index/upsert")
def upsert(request: UpsertRequest) -> dict[str, Any]:
    assert store is not None
    try:
        chunks = store.upsert(request.bizType, request.bizId, request.activityId, request.content)
    except Exception as exc:  # noqa: BLE001
        log.exception("写入向量库失败")
        raise HTTPException(status_code=500, detail=str(exc)) from exc
    return {"bizType": request.bizType, "bizId": request.bizId, "chunks": chunks}


@app.post("/index/delete")
def delete(request: DeleteRequest) -> dict[str, Any]:
    assert store is not None
    store.delete(request.bizType, request.bizId)
    return {"deleted": True}


@app.post("/index/delete-activity")
def delete_activity(request: DeleteActivityRequest) -> dict[str, Any]:
    assert store is not None
    return {"deleted": store.delete_by_activity(request.activityId)}


@app.post("/search")
def search(request: SearchRequest) -> dict[str, Any]:
    assert store is not None
    hits = store.search(request.query, request.activityId, request.bizType, request.topK)
    return {"hits": hits}


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "app:app",
        host=os.getenv("RAG_HOST", "127.0.0.1"),
        port=int(os.getenv("RAG_PORT", "8000")),
        reload=False,
    )

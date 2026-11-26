FROM python:3.11-slim

WORKDIR /app

# chromadb 的部分依赖需要编译工具，安装完再清理，保持镜像体积可控
RUN apt-get update \
    && apt-get install -y --no-install-recommends build-essential \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt \
    && apt-get purge -y --auto-remove build-essential

COPY app.py .

ENV CHROMA_DIR=/app/data/chroma \
    RAG_HOST=0.0.0.0 \
    RAG_PORT=8000

EXPOSE 8000

CMD ["python", "app.py"]

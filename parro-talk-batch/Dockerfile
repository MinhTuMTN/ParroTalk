# Build context: repository root (see docker-compose.yml)
FROM python:3.12-slim
ENV PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 REPO_ROOT=/repo DATA_DIR=/data TZ=Asia/Ho_Chi_Minh
RUN apt-get update && apt-get install -y --no-install-recommends tzdata curl && rm -rf /var/lib/apt/lists/*
WORKDIR /repo
COPY parro-talk-batch/requirements.txt /tmp/requirements.txt
RUN pip install -r /tmp/requirements.txt
# audio service (imported by backfill_edge_tts) + batch console & scripts are copied as defaults;
# docker-compose bind-mounts them read-only so edits don't need a rebuild.
COPY parro-talk-audio-service/app /repo/parro-talk-audio-service/app
COPY parro-talk-batch /repo/parro-talk-batch
RUN useradd -r -u 10001 ops && mkdir /data && chown ops /data
USER ops
EXPOSE 8088
HEALTHCHECK --interval=30s --timeout=5s CMD curl -fsS http://127.0.0.1:8088/healthz || exit 1
CMD ["uvicorn", "app.main:app", "--app-dir", "/repo/parro-talk-batch", "--host", "0.0.0.0", "--port", "8088"]

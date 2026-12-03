from __future__ import annotations

from contextlib import asynccontextmanager
import os

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
import uvicorn

from app.config import PORT
from app.http_client import close_all_clients
from app.validation import normalize_and_check_word
from app.worker import crawl_service, launch_worker_daemon, shutdown_worker


class CrawlRequest(BaseModel):
    word: str


@asynccontextmanager
async def lifespan(app: FastAPI):
    if os.getenv("DISABLE_RABBITMQ_WORKER", "false").lower() != "true":
        launch_worker_daemon()
    try:
        yield
    finally:
        close_all_clients()
        crawl_service.close()
        shutdown_worker()


app = FastAPI(
    title="ParroTalk Vocabulary Crawler Service",
    version="1.0.0",
    lifespan=lifespan,
)


@app.get("/health")
def health_check():
    return {"status": "ok", "service": "parro-talk-vocab-crawler"}


@app.post("/api/v1/crawl")
def crawl_word_endpoint(req: CrawlRequest):
    word = normalize_and_check_word(req.word)
    if not word:
        raise HTTPException(
            status_code=400,
            detail="word must be a non-blank string up to 100 chars without slashes or control chars",
        )
    result = crawl_service.crawl_word(word)
    return result.to_message_dict()


if __name__ == "__main__":
    uvicorn.run("main:app", host="0.0.0.0", port=PORT, reload=False)

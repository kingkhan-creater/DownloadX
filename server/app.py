import os
from typing import Any, Optional

from fastapi import FastAPI, Header, HTTPException, Query
from pydantic import BaseModel
import yt_dlp

app = FastAPI(title="DownloadX Extractor API", version="1.0.0")

API_KEY = os.getenv("API_KEY", "").strip()
YOUTUBE_COOKIES = os.getenv("YOUTUBE_COOKIES", "").strip()
COOKIES_PATH = "/tmp/yt_cookies.txt"

if YOUTUBE_COOKIES:
    with open(COOKIES_PATH, "w", encoding="utf-8") as f:
        f.write(YOUTUBE_COOKIES)


class ExtractRequest(BaseModel):
    url: str


def _verify_key(x_api_key: Optional[str]) -> None:
    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing API key.")


def _extract_info(url: str) -> dict[str, Any]:
    clean_url = url.strip()
    if not clean_url.startswith(("http://", "https://")):
        raise HTTPException(status_code=400, detail="Only http:// and https:// URLs are supported.")

    ydl_opts: dict[str, Any] = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "noplaylist": True,
        "extract_flat": False,
        "extractor_args": {"youtube": {"player_client": ["android", "web"]}},
    }
    if YOUTUBE_COOKIES and os.path.exists(COOKIES_PATH):
        ydl_opts["cookiefile"] = COOKIES_PATH

    try:
        with yt_dlp.YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(clean_url, download=False)
    except Exception as exc:
        raise HTTPException(status_code=422, detail=f"Extraction failed: {exc}") from exc

    if not info:
        raise HTTPException(status_code=404, detail="No media info found.")

    formats_out = []
    for fmt in info.get("formats") or []:
        direct_url = fmt.get("url")
        if not direct_url:
            continue
        vcodec = fmt.get("vcodec") or "none"
        acodec = fmt.get("acodec") or "none"
        has_video = vcodec != "none"
        has_audio = acodec != "none"
        if not has_video and not has_audio:
            continue

        height = fmt.get("height")
        res = f"{height}p" if height else fmt.get("resolution")
        formats_out.append(
            {
                "format_id": str(fmt.get("format_id", "")),
                "ext": fmt.get("ext") or "mp4",
                "resolution": res,
                "vcodec": vcodec,
                "acodec": acodec,
                "has_video": has_video,
                "has_audio": has_audio,
                "filesize": fmt.get("filesize") or fmt.get("filesize_approx"),
                "tbr": fmt.get("tbr"),
                "url": direct_url,
                "http_headers": fmt.get("http_headers") or {},
            }
        )

    return {
        "title": info.get("title") or "video",
        "duration": info.get("duration"),
        "thumbnail": info.get("thumbnail"),
        "webpage_url": info.get("webpage_url") or clean_url,
        "extractor": info.get("extractor_key") or info.get("extractor"),
        "formats": formats_out,
    }


@app.get("/")
@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/extract")
def extract_get(
    url: str = Query(..., description="Video/media page URL"),
    x_api_key: Optional[str] = Header(default=None),
) -> dict[str, Any]:
    _verify_key(x_api_key)
    return _extract_info(url)


@app.post("/extract")
def extract_post(
    body: ExtractRequest,
    x_api_key: Optional[str] = Header(default=None),
) -> dict[str, Any]:
    _verify_key(x_api_key)
    return _extract_info(body.url)

import asyncio
import hashlib
import os
import re
import sqlite3
import tempfile
from pathlib import Path
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Header, HTTPException, Request, Response
from starlette.concurrency import run_in_threadpool

from app.stt.media import MAX_BYTES, STTError, inspect_audio

UPLOAD_TIMEOUT = 120


def router(authenticate):
    routes = APIRouter(prefix="/api/v1", dependencies=[Depends(authenticate)])

    @routes.get("/stt/config")
    def configuration(request: Request):
        return request.app.state.audio.configuration()

    @routes.post("/audio/{audio_id}")
    async def upload(
        audio_id: UUID,
        request: Request,
        sha: Annotated[str, Header(alias="X-Audio-SHA256", pattern="^[a-f0-9]{64}$")],
        fp: Annotated[str, Header(alias="X-STT-Provider", pattern="^[a-f0-9]{64}$")],
        consent: Annotated[str, Header(alias="X-STT-Consent")],
        cloud: Annotated[str, Header(alias="X-STT-Cloud-Consent")] = "false",
        language: Annotated[str, Header(alias="X-Audio-Language")] = "",
    ):
        if consent != "true" or cloud not in {"true", "false"}:
            raise HTTPException(422, "EXPLICIT_CONSENT_REQUIRED")
        if language and not re.fullmatch("[a-z]{2,3}", language):
            raise HTTPException(422, "LANGUAGE")
        store = request.app.state.audio
        store.consent(fp, cloud == "true")
        mime = request.headers.get("content-type", "").split(";")[0]
        length = request.headers.get("content-length")
        if length and (not length.isdigit() or int(length) > MAX_BYTES):
            raise HTTPException(413, "SIZE")
        semaphore = request.app.state.audio_uploads
        if semaphore.locked():
            raise HTTPException(429, "UPLOAD_BUSY")
        async with semaphore:
            fd, name = tempfile.mkstemp(prefix=".upload-", dir=store.root)
            path = Path(name)
            size = 0
            digest = hashlib.sha256()
            try:
                with os.fdopen(fd, "wb") as file:
                    async with asyncio.timeout(UPLOAD_TIMEOUT):
                        async for chunk in request.stream():
                            size += len(chunk)
                            if size > MAX_BYTES:
                                raise HTTPException(413, "SIZE")
                            digest.update(chunk)
                            await run_in_threadpool(file.write, chunk)
                    await run_in_threadpool(file.flush)
                    await run_in_threadpool(os.fsync, file.fileno())
                if digest.hexdigest() != sha:
                    raise HTTPException(422, "HASH")
                duration, _ = await run_in_threadpool(inspect_audio, path, mime)
                created = await run_in_threadpool(
                    store.accept,
                    str(audio_id),
                    path,
                    sha,
                    size,
                    mime,
                    duration,
                    language,
                    fp,
                    cloud == "true",
                )
                result = await run_in_threadpool(store.status, str(audio_id))
                from fastapi.responses import JSONResponse

                return JSONResponse(result, status_code=201 if created else 200)
            except STTError as error:
                raise HTTPException(
                    413 if error.code in {"SIZE", "DURATION"} else 422, error.code
                ) from None
            except TimeoutError:
                raise HTTPException(408, "UPLOAD_TIMEOUT") from None
            except OSError:
                raise HTTPException(507, "AUDIO_STORAGE") from None
            except sqlite3.Error:
                raise HTTPException(503, "AUDIO_DATABASE") from None
            finally:
                path.unlink(missing_ok=True)

    @routes.get("/audio/{audio_id}")
    @routes.get("/audio/{audio_id}/transcription")
    def status(audio_id: UUID, request: Request):
        return request.app.state.audio.status(str(audio_id))

    @routes.delete("/audio/{audio_id}", status_code=204)
    def delete(audio_id: UUID, request: Request):
        request.app.state.audio.delete(str(audio_id))
        return Response(status_code=204)

    @routes.post("/audio/{audio_id}/retry", status_code=202)
    def retry(
        audio_id: UUID,
        request: Request,
        fp: Annotated[str, Header(alias="X-STT-Provider", pattern="^[a-f0-9]{64}$")],
        consent: Annotated[str, Header(alias="X-STT-Consent")],
        cloud: Annotated[str, Header(alias="X-STT-Cloud-Consent")] = "false",
    ):
        if consent != "true" or cloud not in {"true", "false"}:
            raise HTTPException(422, "EXPLICIT_CONSENT_REQUIRED")
        request.app.state.audio.retry(str(audio_id), fp, cloud == "true")
        return request.app.state.audio.status(str(audio_id))

    return routes

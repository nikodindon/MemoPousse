"""Synchronous worker core, injectable without network for deterministic tests."""

import sqlite3

from pydantic import ValidationError

from app.ai.models import parse_extraction
from app.ai.provider import OpenAIAdapter, ProviderError
from app.ai.storage import AIStore


class Worker:
    def __init__(self, queue: AIStore, adapter=None):
        self.queue = queue
        self.adapter = adapter if adapter is not None else OpenAIAdapter(queue.settings)

    def run_once(self) -> bool:
        job = self.queue.claim()
        if job is None:
            return False
        try:
            completion = self.adapter.complete(
                job["text"],
                job["language"],
                repair=job["error_code"] in {"INVALID_OUTPUT", "TRUNCATED", "EMPTY"},
            )

            extraction = parse_extraction(completion.content, job["text"])
            self.queue.finish(job, completion, extraction)
        except ProviderError as error:
            self.queue.fail(job, error.code)
        except (ValidationError, ValueError):
            self.queue.fail(job, "INVALID_OUTPUT")
        except sqlite3.Error:
            self.queue.fail(job, "STORAGE")
        except Exception:
            # Never persist exception text, prompts, raw responses or credentials.
            self.queue.fail(job, "INTERNAL")
        return True

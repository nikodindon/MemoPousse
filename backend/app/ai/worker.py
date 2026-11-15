"""Synchronous worker core, injectable without network for deterministic tests."""

import json
import sqlite3

from pydantic import ValidationError

from app.ai.models import Extraction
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

            def unique(pairs):
                value = {}
                for key, item in pairs:
                    if key in value:
                        raise ValueError("Duplicate JSON key")
                    value[key] = item
                return value

            def constant(_):
                raise ValueError("Invalid JSON constant")

            extraction = Extraction.model_validate(
                json.loads(completion.content, object_pairs_hook=unique, parse_constant=constant)
            )
            extraction.grounded_items(job["text"])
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

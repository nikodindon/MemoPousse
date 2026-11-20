"""Card task executed by the existing supervised AI worker, with an injectable adapter."""

from app.ai.provider import OpenAIAdapter, ProviderError
from app.cards.models import parse_batch
from app.cards.prompt import messages


class CardWorker:
    def __init__(self, queue, adapter=None):
        self.queue = queue
        self.adapter = adapter if adapter is not None else OpenAIAdapter(queue.settings)

    def run_once(self):
        job = self.queue.claim()
        if job is None:
            return False
        try:
            completion = self.adapter.complete(
                "",
                job["language"],
                prompt_messages=messages(job["knowledge"], job["evidence"], job["language"]),
            )
            batch = parse_batch(completion.content, job["evidence"], job["source_start"])
            self.queue.finish(job, completion, batch)
        except ProviderError as error:
            self.queue.finish(job, error=error.code)
        except (ValueError, UnicodeError):
            self.queue.finish(job, error="INVALID_OUTPUT")
        except Exception:
            self.queue.finish(job, error="INTERNAL")
        return True

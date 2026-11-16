from app.stt.engines import SupervisedEngine
from app.stt.media import STTError


class STTWorker:
    def __init__(self, store, engine=None):
        self.store = store
        self.engine = engine or SupervisedEngine(store.settings)

    def run_once(self):
        job = self.store.claim()
        if not job:
            return False
        try:
            result = self.engine.transcribe(
                self.store.root / job["filename"], job["language"], job["mime"], job["sha256"]
            )
            self.store.finish(job, result=result)
        except STTError as e:
            self.store.finish(job, error=e.code)
        except Exception:
            self.store.finish(job, error="INTERNAL")
        return True

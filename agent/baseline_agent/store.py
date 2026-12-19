"""baseline_store: saves verified baselines on this device only (JSON + a photo copy)."""
from __future__ import annotations

import json
import os
import shutil
import time
import uuid
from pathlib import Path

DEFAULT_DIR = Path(os.environ.get("BASELINE_AGENT_DIR", Path.home() / ".baseline_agent"))


class BaselineStore:
    def __init__(self, root: Path | str = DEFAULT_DIR):
        self.root = Path(root)
        (self.root / "baselines").mkdir(parents=True, exist_ok=True)
        try:
            os.chmod(self.root, 0o700)  # owner only; photos and recordings are private
        except OSError:
            pass

    def save(self, record: dict, photo_path: str | None) -> dict:
        bid = time.strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:6]
        folder = self.root / "baselines" / bid
        folder.mkdir()
        if photo_path:
            dest = folder / ("photo" + Path(photo_path).suffix.lower())
            shutil.copyfile(photo_path, dest)
            record["photo"] = str(dest)
        record["id"] = bid
        record["saved_at"] = time.strftime("%Y-%m-%dT%H:%M:%S%z")
        (folder / "baseline.json").write_text(json.dumps(record, indent=2))
        return {"id": bid, "path": str(folder)}

    def load(self, bid: str) -> dict:
        return json.loads((self.root / "baselines" / bid / "baseline.json").read_text())

    def list(self) -> list[str]:
        return sorted(p.name for p in (self.root / "baselines").iterdir() if p.is_dir())

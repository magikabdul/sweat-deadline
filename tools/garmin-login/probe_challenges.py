"""Read-only probe of the Garmin Connect challenge endpoints.

Loads the tokens written by garmin_login.py, calls each challenge endpoint
once and saves the raw responses under ~/.sweat-deadline/raw/<timestamp>/,
outside the repository. The console shows only HTTP outcomes and response
shapes, never the data, because the responses contain personal data.

Used by the Garmin spike (roadmap step 2); not part of the application.
"""

from __future__ import annotations

import argparse
import json
import logging
import sys
from datetime import datetime
from pathlib import Path
from typing import Any

from garmin_login import DEFAULT_TOKEN_FILE

RAW_DIR = Path.home() / ".sweat-deadline" / "raw"

# name -> (path, query parameters); GET only.
ENDPOINTS: dict[str, tuple[str, dict[str, Any] | None]] = {
    "badge_non_completed": (
        "/badgechallenge-service/badgeChallenge/non-completed",
        {"start": 1, "limit": 100},
    ),
    "badge_completed": (
        "/badgechallenge-service/badgeChallenge/completed",
        {"start": 1, "limit": 20},
    ),
    "badge_available": (
        "/badgechallenge-service/badgeChallenge/available",
        {"start": 1, "limit": 100},
    ),
    "adhoc_non_completed": ("/adhocchallenge-service/adHocChallenge/nonCompleted", None),
    "adhoc_historical": (
        "/adhocchallenge-service/adHocChallenge/historical",
        {"start": 0, "limit": 20},
    ),
    "virtual_in_progress": (
        "/badgechallenge-service/virtualChallenge/inProgress",
        {"start": 1, "limit": 100},
    ),
    "virtual_available": (
        "/badgechallenge-service/virtualChallenge/available",
        {"start": 1, "limit": 100},
    ),
}


def shape(value: Any, depth: int = 0) -> str:
    """Describe the structure of a JSON value without any of its data."""
    if isinstance(value, list):
        inner = shape(value[0], depth + 1) if value else "-"
        return f"list[{len(value)}] of {inner}"
    if isinstance(value, dict):
        if depth > 0:
            return f"object({len(value)} keys)"
        return "object keys: " + ", ".join(sorted(value))
    return type(value).__name__


def probe(api: Any, names: list[str], out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    for name in names:
        path, params = ENDPOINTS[name]
        try:
            data = api.connectapi(path, params=params)
        except Exception as err:  # noqa: BLE001 - record the outcome and go on
            print(f"{name}: FAILED {type(err).__name__}: {err}")
            continue
        (out_dir / f"{name}.json").write_text(
            json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8"
        )
        print(f"{name}: OK {shape(data)}")


def extra_get(api: Any, path: str, out_dir: Path, name: str) -> None:
    """Fetch one more read-only path (e.g. a challenge detail) and save it."""
    if not path.startswith("/") or "?" in path:
        raise SystemExit("Give an API path such as /badgechallenge-service/...")
    try:
        data = api.connectapi(path)
    except Exception as err:  # noqa: BLE001
        print(f"{name}: FAILED {type(err).__name__}: {err}")
        return
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / f"{name}.json").write_text(
        json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    print(f"{name}: OK {shape(data)}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--tokens", type=Path, default=DEFAULT_TOKEN_FILE)
    parser.add_argument(
        "--only", nargs="*", choices=sorted(ENDPOINTS), help="probe only these endpoints"
    )
    parser.add_argument("--get", help="one extra read-only API path to fetch and save")
    parser.add_argument("--name", default="extra", help="file name for --get")
    args = parser.parse_args()

    logging.basicConfig(level=logging.WARNING)
    logging.getLogger("garminconnect").setLevel(logging.ERROR)
    from garminconnect import Garmin

    token_file = args.tokens.expanduser()
    if not token_file.is_file():
        print("No token file; run garmin_login.py first.", file=sys.stderr)
        return 1
    api = Garmin()
    # Loads the tokens; refreshes and rewrites them only if they expire soon.
    api.login(str(token_file))
    out_dir = RAW_DIR / datetime.now().strftime("%Y%m%d-%H%M%S")
    if args.get:
        extra_get(api.client, args.get, out_dir, args.name)
    else:
        probe(api.client, args.only or list(ENDPOINTS), out_dir)
    print(f"Raw responses: {out_dir}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

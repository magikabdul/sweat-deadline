"""One-time Garmin Connect login for sweat-deadline.

Prompts for e-mail, password (hidden) and the MFA code, logs in once with the
python-garminconnect library and stores only the resulting tokens in a file
outside the repository. Existing valid tokens are reused (and refreshed when
they are about to expire), because Garmin answers repeated logins with
HTTP 429.

The password, the MFA code and the tokens are never printed or logged. The
only things printed are the token file location and token lifetimes.
"""

from __future__ import annotations

import argparse
import base64
import getpass
import json
import logging
import sys
from datetime import UTC, datetime
from pathlib import Path
from typing import Any

DEFAULT_TOKEN_FILE = Path.home() / ".sweat-deadline" / "garmin_tokens.json"


def decode_jwt_claims(token: str | None) -> dict[str, Any] | None:
    """Return the payload of a JWT without verifying it, or None if it is not one."""
    if not token:
        return None
    parts = token.split(".")
    if len(parts) < 2:
        return None
    try:
        padded = parts[1] + "=" * (-len(parts[1]) % 4)
        payload = json.loads(base64.urlsafe_b64decode(padded).decode())
    except (ValueError, UnicodeDecodeError):
        return None
    return payload if isinstance(payload, dict) else None


def describe_lifetime(name: str, token: str | None, now: datetime) -> str:
    """Describe when a token was issued and when it expires, without its value."""
    if not token:
        return f"{name}: missing"
    claims = decode_jwt_claims(token)
    if claims is None:
        return f"{name}: present (opaque, lifetime unknown)"
    exp = claims.get("exp")
    iat = claims.get("iat")
    if not isinstance(exp, int | float) or isinstance(exp, bool):
        return f"{name}: present (no expiry claim)"
    expires = datetime.fromtimestamp(exp, UTC)
    text = f"{name}: expires {expires:%Y-%m-%d %H:%M} UTC"
    if isinstance(iat, int | float) and not isinstance(iat, bool):
        text += f", lifetime {(exp - iat) / 3600:.1f} h"
    left = (expires - now).total_seconds()
    text += " (expired)" if left <= 0 else f", {left / 3600:.1f} h left"
    return text


def token_report(client: Any, now: datetime | None = None) -> list[str]:
    """Lines describing the tokens held by a garminconnect Client."""
    now = now or datetime.now(UTC)
    return [
        describe_lifetime("access token", client.di_token, now),
        describe_lifetime("refresh token", client.di_refresh_token, now),
    ]


def ask_credentials() -> tuple[str, str]:
    email = input("Garmin e-mail: ").strip()
    password = getpass.getpass("Garmin password (hidden): ")
    if not email or not password:
        raise SystemExit("E-mail and password are required.")
    return email, password


def ask_mfa_code() -> str:
    return input("MFA code from Garmin (e-mail or authenticator app): ").strip()


def try_stored_tokens(
    garmin_cls: Any, token_file: Path, auth_error: type[BaseException]
) -> Any | None:
    """Log in with stored tokens only; return the API object or None.

    Only an authentication error (missing or unreadable tokens, or tokens
    Garmin rejects with 401/403) leads to a new login. Rate limits (429),
    timeouts and server errors propagate: they say nothing about the tokens,
    and a login attempt during a rate limit would only extend the lockout.
    """
    if not token_file.is_file():
        return None
    api = garmin_cls()
    try:
        # With a token path and no credentials the library loads the tokens,
        # refreshes them when they expire soon (writing them back) and loads
        # the profile, which fails if Garmin no longer accepts them.
        api.login(str(token_file))
    except auth_error as err:
        print(f"Stored tokens cannot be used ({type(err).__name__}); a new login is needed.")
        return None
    return api


def login_with_credentials(garmin_cls: Any, token_file: Path) -> Any:
    email, password = ask_credentials()
    api = garmin_cls(email=email, password=password, prompt_mfa=ask_mfa_code)
    del password
    # No token path here: given one, the library would reuse the stored tokens
    # instead of logging in, which defeats --force.
    api.login()
    # dump() writes atomically with owner-only permissions.
    api.client.dump(str(token_file))
    return api


def run(
    token_file: Path, force: bool, garmin_cls: Any, auth_error: type[BaseException]
) -> int:
    api = None if force else try_stored_tokens(garmin_cls, token_file, auth_error)
    if api is not None:
        print("Stored tokens are valid; no login was needed.")
    else:
        print("Logging in to Garmin Connect. This can take up to a minute.")
        api = login_with_credentials(garmin_cls, token_file)
        print("Login succeeded.")
    print(f"Token file: {token_file}")
    for line in token_report(api.client):
        print(f"  {line}")
    return 0


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--tokens",
        type=Path,
        default=DEFAULT_TOKEN_FILE,
        help=f"token file to read and write (default: {DEFAULT_TOKEN_FILE})",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="log in again even if the stored tokens still work",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    # The library logs at DEBUG level only; keep it quiet so nothing about the
    # session reaches the console.
    logging.basicConfig(level=logging.WARNING)
    logging.getLogger("garminconnect").setLevel(logging.ERROR)

    # Imported late so --help works without the library.
    from garminconnect import Garmin, GarminConnectAuthenticationError

    try:
        return run(args.tokens.expanduser(), args.force, Garmin, GarminConnectAuthenticationError)
    except KeyboardInterrupt:
        print("\nCancelled.")
        return 130
    except Exception as err:  # noqa: BLE001 - report the failure class only
        print(f"Login failed: {type(err).__name__}: {err}", file=sys.stderr)
        print("If Garmin reported too many requests, wait at least an hour.", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())

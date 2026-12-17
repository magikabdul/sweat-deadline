"""Unit tests for garmin_login.py; run with: python -m unittest -v"""

import base64
import json
import tempfile
import unittest
from datetime import UTC, datetime
from pathlib import Path
from unittest import mock

import garmin_login


def jwt(payload: dict) -> str:
    def part(obj: dict) -> str:
        return base64.urlsafe_b64encode(json.dumps(obj).encode()).decode().rstrip("=")

    return f"{part({'alg': 'RS256'})}.{part(payload)}.signature"


NOW = datetime(2026, 12, 17, 12, 0, tzinfo=UTC)
NOW_TS = int(NOW.timestamp())


class FakeClient:
    def __init__(self) -> None:
        self.di_token = jwt({"iat": NOW_TS - 3600, "exp": NOW_TS + 3600})
        self.di_refresh_token = "opaque-refresh"
        self.dumped_to: str | None = None

    def dump(self, path: str) -> None:
        self.dumped_to = path
        Path(path).write_text("{}", encoding="utf-8")


class FakeAuthError(Exception):
    pass


class FakeGarmin:
    instances: list["FakeGarmin"] = []
    stored_tokens_work = True
    stored_tokens_error: Exception | None = None

    def __init__(self, email=None, password=None, prompt_mfa=None) -> None:
        self.email, self.password, self.prompt_mfa = email, password, prompt_mfa
        self.client = FakeClient()
        self.login_args: tuple = ()
        FakeGarmin.instances.append(self)

    def login(self, *args) -> None:
        self.login_args = args
        if args and FakeGarmin.stored_tokens_error is not None:
            raise FakeGarmin.stored_tokens_error
        if args and not FakeGarmin.stored_tokens_work:
            raise FakeAuthError("token rejected")
        if self.prompt_mfa:
            self.prompt_mfa()


class JwtTest(unittest.TestCase):
    def test_decodes_payload(self) -> None:
        self.assertEqual(garmin_login.decode_jwt_claims(jwt({"exp": 5})), {"exp": 5})

    def test_rejects_non_jwt(self) -> None:
        for value in (None, "", "opaque", "a.!!!.c"):
            self.assertIsNone(garmin_login.decode_jwt_claims(value))

    def test_describes_lifetime(self) -> None:
        token = jwt({"iat": NOW_TS - 3600, "exp": NOW_TS + 7200})
        text = garmin_login.describe_lifetime("access token", token, NOW)
        self.assertIn("lifetime 3.0 h", text)
        self.assertIn("2.0 h left", text)
        self.assertNotIn(token, text)

    def test_describes_expired_missing_and_opaque(self) -> None:
        expired = jwt({"exp": NOW_TS - 1})
        self.assertIn("(expired)", garmin_login.describe_lifetime("t", expired, NOW))
        self.assertEqual(garmin_login.describe_lifetime("t", None, NOW), "t: missing")
        self.assertIn("opaque", garmin_login.describe_lifetime("t", "abc", NOW))
        self.assertIn("no expiry", garmin_login.describe_lifetime("t", jwt({}), NOW))


class RunTest(unittest.TestCase):
    def setUp(self) -> None:
        FakeGarmin.instances = []
        FakeGarmin.stored_tokens_work = True
        FakeGarmin.stored_tokens_error = None
        self.tmp = tempfile.TemporaryDirectory()
        self.token_file = Path(self.tmp.name) / "tokens.json"

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def test_reuses_valid_stored_tokens_without_prompting(self) -> None:
        self.token_file.write_text("{}", encoding="utf-8")
        with mock.patch("builtins.input") as ask, mock.patch("getpass.getpass") as hidden:
            self.assertEqual(garmin_login.run(self.token_file, False, FakeGarmin, FakeAuthError), 0)
        ask.assert_not_called()
        hidden.assert_not_called()
        self.assertEqual(len(FakeGarmin.instances), 1)

    def test_logs_in_when_stored_tokens_fail_and_never_prints_secrets(self) -> None:
        self.token_file.write_text("{}", encoding="utf-8")
        FakeGarmin.stored_tokens_work = False
        with (
            mock.patch("builtins.input", side_effect=["me@example.com", "123456"]),
            mock.patch("getpass.getpass", return_value="s3cret-pw"),
            mock.patch("builtins.print") as printed,
        ):
            self.assertEqual(garmin_login.run(self.token_file, False, FakeGarmin, FakeAuthError), 0)
        fresh = FakeGarmin.instances[-1]
        self.assertEqual(fresh.login_args, ())
        self.assertEqual(fresh.client.dumped_to, str(self.token_file))
        output = " ".join(str(c) for c in printed.call_args_list)
        for secret in ("s3cret-pw", "123456", fresh.client.di_token, "opaque-refresh"):
            self.assertNotIn(secret, output)

    def test_rate_limit_on_stored_tokens_does_not_trigger_a_login(self) -> None:
        self.token_file.write_text("{}", encoding="utf-8")
        FakeGarmin.stored_tokens_error = RuntimeError("HTTP 429")
        with (
            mock.patch("builtins.input") as ask,
            mock.patch("getpass.getpass") as hidden,
            self.assertRaises(RuntimeError),
        ):
            garmin_login.run(self.token_file, False, FakeGarmin, FakeAuthError)
        ask.assert_not_called()
        hidden.assert_not_called()

    def test_force_skips_stored_tokens(self) -> None:
        self.token_file.write_text("{}", encoding="utf-8")
        with (
            mock.patch("builtins.input", side_effect=["me@example.com", "123456"]),
            mock.patch("getpass.getpass", return_value="pw"),
        ):
            garmin_login.run(self.token_file, True, FakeGarmin, FakeAuthError)
        self.assertEqual(len(FakeGarmin.instances), 1)
        self.assertEqual(FakeGarmin.instances[0].email, "me@example.com")

    def test_missing_credentials_abort(self) -> None:
        with (
            mock.patch("builtins.input", return_value=""),
            mock.patch("getpass.getpass", return_value=""),
            self.assertRaises(SystemExit),
        ):
            garmin_login.run(self.token_file, False, FakeGarmin, FakeAuthError)

    def test_main_reports_failure_without_traceback(self) -> None:
        with (
            mock.patch.object(garmin_login, "run", side_effect=RuntimeError("HTTP 429")),
            mock.patch("sys.stderr"),
        ):
            self.assertEqual(garmin_login.main(["--tokens", str(self.token_file)]), 1)


if __name__ == "__main__":
    unittest.main()

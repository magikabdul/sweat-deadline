# garmin-login

One-time Garmin Connect login for sweat-deadline, run on the owner's own computer. It asks for the
e-mail, the password (hidden) and the MFA code, logs in once through
[python-garminconnect](https://github.com/cyberjunky/python-garminconnect) (pinned in
`requirements.txt`) and writes **only the tokens** to `~/.sweat-deadline/garmin_tokens.json`,
outside the repository. The password never leaves this computer except to Garmin.

- Valid stored tokens are reused, and refreshed when they are about to expire; a new login happens
  only when they no longer work (or with `--force`). Garmin answers repeated logins with HTTP 429.
- Nothing secret is printed: only the token file location and the token lifetimes.
- The token file holds a refresh token that gives access to the Garmin account. Do not commit,
  paste or share it.
- Garmin rotates the refresh token on every refresh. Once the tokens are handed over to the
  application, the application owns them: delete the local file, and log in with `--force` the
  next time the tool is needed.

`probe_challenges.py` is the read-only probe used by the Garmin spike: it calls the challenge
endpoints once and saves the raw responses under `~/.sweat-deadline/raw/`, also outside the
repository. Findings are in [docs/garmin/integration.md](../../docs/garmin/integration.md).

## Usage (Windows, PowerShell)

Requires Python 3.12 or newer. Run the commands from the repository root.

Create a virtual environment outside the repository:

```powershell
python -m venv "$HOME\.sweat-deadline\venv"
```

Install the pinned dependencies:

```powershell
& "$HOME\.sweat-deadline\venv\Scripts\python.exe" -m pip install -r tools\garmin-login\requirements.txt
```

Log in (or check that the stored tokens still work):

```powershell
& "$HOME\.sweat-deadline\venv\Scripts\python.exe" tools\garmin-login\garmin_login.py
```

Force a new login even though the stored tokens work:

```powershell
& "$HOME\.sweat-deadline\venv\Scripts\python.exe" tools\garmin-login\garmin_login.py --force
```

Probe the challenge endpoints (read-only):

```powershell
& "$HOME\.sweat-deadline\venv\Scripts\python.exe" tools\garmin-login\probe_challenges.py
```

Run the unit tests (no network, no Garmin account needed):

```powershell
Push-Location tools\garmin-login; & "$HOME\.sweat-deadline\venv\Scripts\python.exe" -m unittest -v; Pop-Location
```

## Code quality

These scripts are a local tool, not part of the deployed application: Sonar analyses only
`src/main` and `frontend/src` (see `sonar.sources` in `pom.xml`), so they do not count towards the
coverage gate. The unit tests cover the token handling of `garmin_login.py`.

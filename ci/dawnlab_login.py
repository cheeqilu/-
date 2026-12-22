"""Keep sideload's interactive prompts on the private terminal. No terminal transcript."""
from pathlib import Path
import sys
from sideload import cli, errors, trust


def describe(exc):
    if isinstance(exc, errors.UsageError):
        return "input", True
    if isinstance(exc, errors.TwoFactorError):
        return "two-factor", False
    if isinstance(exc, errors.AnisetteError):
        return "native-provider", False
    if isinstance(exc, errors.KeychainError):
        return "keychain", False
    if isinstance(exc, errors.DeveloperAPIError):
        return "developer-team", False
    message = exc.message.lower()
    if isinstance(exc, errors.AuthError) and message.startswith("could not reach apple's grand slam service:"):
        transient = any(x in message for x in ("nameresolutionerror", "failed to establish a new connection", "connecttimeout"))
        return "network", transient
    return "authentication", False


def main():
    trust.configure_system_trust()
    try:
        return cli.cmd_auth_login(cli.build_parser().parse_args(["auth", "login"]))
    except errors.SideloadError as exc:
        stage, retry = describe(exc)
        Path("failed-" + stage).touch()
        print("error:", exc.message, file=sys.stderr)
        if exc.hint:
            print("hint:", exc.hint, file=sys.stderr)
        return 10 if retry else 1
    finally:
        cli.ipa_mod.cleanup_work_dirs()


if __name__ == "__main__":
    raise SystemExit(main())

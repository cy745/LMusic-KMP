"""Sign in order, retrying only the file that lost Apple's timestamp service."""

import os
import subprocess
import sys
import time


def sign(identity, paths):
    for path in paths:
        command = ["codesign", "--force", "--sign", identity]
        if identity != "-":
            command.append("--timestamp")
            if not path.endswith(".dmg"):
                command.extend(["--options", "runtime"])
        command.append(path)

        for delay in (3, 10, 30, None):
            try:
                result = subprocess.run(
                    command, stderr=subprocess.PIPE, text=True, timeout=20,
                    env={**os.environ, "LC_ALL": "C"},
                )
            except subprocess.TimeoutExpired:
                print(f"codesign timed out after 20s: {path}", file=sys.stderr)
                return 124
            sys.stderr.write(result.stderr)
            if result.returncode == 0:
                break
            if delay is None or "The timestamp service is not available." not in result.stderr:
                return result.returncode
            print(f"Retrying {path} in {delay}s", file=sys.stderr, flush=True)
            time.sleep(delay)
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit("usage: sign_macos.py IDENTITY FILE [FILE ...]")
    sys.exit(sign(sys.argv[1], sys.argv[2:]))

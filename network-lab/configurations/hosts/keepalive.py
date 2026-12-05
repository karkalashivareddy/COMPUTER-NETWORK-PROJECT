"""Keep idle lab hosts alive with a harmless loop.

Alpine Python containers have no default long-running process, so the client
containers run this instead of exiting immediately. It does not generate
traffic; traffic.py owns that role.
"""

from __future__ import annotations

import time


def main() -> None:
    print("keepalive started; sleeping", flush=True)
    while True:
        time.sleep(3600)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Linux QA watchdog. Signals only the owned child session's process group."""
import os
import signal
import subprocess
import sys
import time

GRACE = 10.0
REAP_LIMIT = 2.0
POLL = 0.05


def child_exited(pid):
    # WNOWAIT is central: reserve the group leader PID until all group
    # termination signals have been sent. Popen.poll()/wait() would reap it.
    info = os.waitid(os.P_PID, pid, os.WEXITED | os.WNOHANG | os.WNOWAIT)
    return info is not None and info.si_pid == pid


def signal_group(pid, sig):
    try:
        os.killpg(pid, sig)
    except ProcessLookupError:
        pass


def status(rc):
    return rc if rc >= 0 else 128 - rc


def stop_group(proc, cause):
    # Keep the direct leader unreaped through the whole grace interval, even
    # if it exits immediately on TERM. A surviving same-group descendant
    # must still receive KILL. Its group ID cannot be reassigned while the
    # original direct leader PID remains reserved.
    signal_group(proc.pid, signal.SIGTERM)
    end = time.monotonic() + GRACE
    while time.monotonic() < end:
        time.sleep(min(POLL, max(0, end - time.monotonic())))
    signal_group(proc.pid, signal.SIGKILL)
    try:
        rc = proc.wait(timeout=REAP_LIMIT)
    except subprocess.TimeoutExpired:
        # Uninterruptible host I/O can delay reaping even after SIGKILL.
        # Do not wait indefinitely; the runner remains failed.
        rc = -signal.SIGKILL
    if cause in (signal.SIGINT, signal.SIGTERM):
        return 128 + cause
    return 137 if rc == -signal.SIGKILL else 124


def supervise(duration, argv):
    cancellation = [None]

    def cancel(signum, _frame):
        if cancellation[0] is None:
            cancellation[0] = signum

    signal.signal(signal.SIGINT, cancel)
    signal.signal(signal.SIGTERM, cancel)
    # Undo an inherited SIGCHLD ignore disposition, which would otherwise
    # allow the kernel to auto-reap a child before WNOWAIT can reserve its PID.
    signal.signal(signal.SIGCHLD, signal.SIG_DFL)
    deadline = time.monotonic() + duration
    if cancellation[0] is not None:
        return 128 + cancellation[0]
    try:
        proc = subprocess.Popen(argv, start_new_session=True, close_fds=True)
    except FileNotFoundError:
        return 127
    except PermissionError:
        return 126
    except OSError:
        return 125
    # Popen's successful start_new_session establishes the group before exec.
    # No poll/wait has run, and the original leader remains our unreaped child.
    try:
        while True:
            if cancellation[0] is not None:
                return stop_group(proc, cancellation[0])
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                return stop_group(proc, None)
            if child_exited(proc.pid):
                if cancellation[0] is not None:
                    return stop_group(proc, cancellation[0])
                # Normal child completion: preserve exact exit status. No
                # blanket cleanup of unrelated or intentionally detached daemons.
                return status(proc.wait())
            time.sleep(min(POLL, remaining))
    except (OSError, ChildProcessError):
        # If waitid cannot establish that the leader is still our child,
        # do not risk signalling a reused process-group ID.
        print('QA watchdog observation refused', file=sys.stderr)
        return 125


def main():
    if (sys.platform != 'linux' or not hasattr(os, 'WNOWAIT') or len(sys.argv) < 4
            or sys.argv[2] != '--' or not sys.argv[1].isascii()
            or not sys.argv[1].isdigit() or len(sys.argv[1]) > 4):
        return 125
    duration = int(sys.argv[1])
    if not 1 <= duration <= 4800:
        return 125
    return supervise(duration, sys.argv[3:])


if __name__ == '__main__':
    sys.exit(main())

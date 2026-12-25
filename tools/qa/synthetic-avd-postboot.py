#!/usr/bin/env python3
"""Fail-closed, bounded postboot gate for one fresh synthetic API35 AVD."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
from dataclasses import dataclass

SERIAL = 'emulator-5554'
SERVICES = {'input', 'wifi', 'phone', 'webviewupdate', 'settings'}
ATTEMPTS = 3
READINESS_ATTEMPTS = 6
MAX = 131072
FAILURES = {'ACTIVE_MISSING', 'ACTIVE_MALFORMED', 'ACTIVE_AMBIGUOUS',
            'VERSION_BELOW_MINIMUM', 'OUTPUT_LIMIT', 'DECODE_FAILED', 'INPUT_REFUSED'}


class Refused(Exception):
    pass


@dataclass
class Reply:
    code: int
    out: str
    err: str = ''


def invoke(argv):
    try:
        # Temporary file capture avoids an unbounded allocation by subprocess.PIPE.
        with tempfile.TemporaryFile() as out, tempfile.TemporaryFile() as err:
            p = subprocess.run(argv, stdout=out, stderr=err, timeout=10, check=False)
            if out.tell() > MAX or err.tell() > MAX:
                return Reply(1, '', 'limit')
            out.seek(0)
            err.seek(0)
            return Reply(p.returncode, out.read().decode('utf-8', 'strict'),
                         err.read().decode('utf-8', 'strict'))
    except subprocess.TimeoutExpired:
        return Reply(124, '')
    except (OSError, UnicodeError):
        return Reply(1, '', 'refused')


def atomic(path, content):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        temp = Path(f.name)
        try:
            f.write(content.encode('utf-8'))
            f.flush()
            os.fsync(f.fileno())
            os.replace(temp, path)
        finally:
            temp.unlink(missing_ok=True)


class Gate:
    def __init__(self, adb, webview, status, run=invoke, pause=time.sleep):
        self.adb, self.webview, self.status = adb, webview, status
        self.run, self.pause = run, pause

    def mark(self, stage, reason):
        atomic(self.status, stage + ' ' + reason + '\n')

    def adb_call(self, *args):
        return self.run([str(self.adb), '-s', SERIAL, *args])

    @staticmethod
    def clean(reply):
        return reply.code == 0 and not reply.err

    def identity(self):
        for args, lines in [
            (('emu', 'avd', 'name'), ['office-synthetic', 'OK']),
            (('get-state',), ['device']),
            (('shell', 'getprop', 'sys.boot_completed'), ['1']),
            (('shell', 'getprop', 'ro.product.cpu.abi'), ['x86_64']),
            (('shell', 'getprop', 'ro.build.version.sdk'), ['35']),
            (('shell', 'wm', 'size'), ['Physical size: 944x1890']),
            (('shell', 'wm', 'density'), ['Physical density: 420']),
        ]:
            reply = self.adb_call(*args)
            if not self.clean(reply) or reply.out.splitlines() != lines:
                return False
        return True

    def fail(self, stage, reason):
        self.mark(stage, reason)
        raise Refused()

    def services_ready(self):
        reply = self.adb_call('shell', 'cmd', '-l')
        if not self.clean(reply):
            return False, 'timeout' if reply.code == 124 else 'command_failed'
        lines = reply.out.splitlines()
        if not lines or lines[0] != 'Currently running services:':
            return False, 'verification_failed'
        names = [line.strip() for line in lines[1:]]
        if (len(names) != len(set(names)) or
                any(not re.fullmatch(r'[A-Za-z0-9_./:$-]+', name) for name in names)):
            return False, 'verification_failed'
        return SERVICES <= set(names), 'verification_failed'

    def ready(self):
        self.mark('readiness', 'pending')
        for attempt in range(READINESS_ATTEMPTS):
            if not self.identity():
                self.fail('readiness', 'verification_failed')
            ready, reason = self.services_ready()
            if ready:
                return
            if attempt + 1 < READINESS_ATTEMPTS:
                self.pause(2)
        self.fail('readiness', reason)

    def command(self, stage, *args, empty=True):
        self.mark(stage, 'pending')
        for attempt in range(ATTEMPTS):
            # Recheck exact emulator identity before every action/retry.
            if not self.identity():
                self.fail(stage, 'verification_failed')
            reply = self.adb_call(*args)
            if self.clean(reply) and (not empty or not reply.out.strip()):
                return reply.out
            # Only status20 with documented missing-service diagnostic is transient.
            error = (reply.out + '\n' + reply.err).strip()
            transient = reply.code == 20 and (
                error in {'cmd: Unable to get default service manager!',
                          'dumpsys: Unable to get default service manager!'} or
                error in {'cmd: Can\'t find service: ' + service for service in SERVICES})
            # A timeout may leave side effects unknown; never reinject a key.
            if stage != 'unlock' and reply.code == 124:
                transient = True
            if not transient or attempt + 1 == ATTEMPTS:
                self.fail(stage, 'timeout' if reply.code == 124 else 'command_failed')
            self.pause(2)
        self.fail(stage, 'command_failed')

    def offline(self):
        self.mark('offline_verify', 'pending')
        reason = 'verification_failed'
        consecutive = 0
        for attempt in range(ATTEMPTS):
            if not self.identity():
                self.fail('offline_verify', 'verification_failed')
            wifi = self.adb_call('shell', 'cmd', 'wifi', 'status')
            wifi_on = self.adb_call('shell', 'settings', 'get', 'global', 'wifi_on')
            data = self.adb_call('shell', 'settings', 'get', 'global', 'mobile_data')
            sim = self.adb_call('shell', 'getprop', 'persist.radio.multisim.config')
            # API35 WifiShellCommand prints one explicit enabled/disabled line.
            lines = [line.strip() for line in wifi.out.splitlines()]
            states = [line for line in lines if line in ('Wifi is enabled', 'Wifi is disabled')]
            # Android's status labels any non-enabled state disabled, so also
            # require the persisted setting and two consecutive readbacks.
            # Global mobile_data is only singleton for single-SIM; refuse DSDS/DSDA.
            if (self.clean(wifi) and states == ['Wifi is disabled'] and
                    not any(line.startswith('Wifi is connected to ') for line in lines) and
                    self.clean(wifi_on) and wifi_on.out.splitlines() == ['0'] and
                    self.clean(data) and data.out.splitlines() == ['0'] and
                    self.clean(sim) and sim.out.strip() in ('', 'ssss')):
                consecutive += 1
                if consecutive == 2:
                    return
            else:
                consecutive = 0
            replies = (wifi, wifi_on, data, sim)
            if any(r.code == 124 for r in replies):
                reason = 'timeout'
            elif any(not self.clean(r) for r in replies):
                reason = 'command_failed'
            else:
                reason = 'verification_failed'
            if attempt + 1 < ATTEMPTS:
                self.pause(2)
        self.fail('offline_verify', reason)

    def execute(self):
        self.ready()
        self.command('unlock', 'shell', 'input', 'keyevent', '82')
        self.command('wifi_disable', 'shell', 'svc', 'wifi', 'disable')
        self.command('data_disable', 'shell', 'svc', 'data', 'disable')
        self.offline()
        # AOSP API35 WebViewUpdateServiceImpl can explicitly report no current
        # package during bring-up. Retry only absence, never an old/ambiguous or
        # malformed active provider. Keep all reads private and offline reverified.
        for attempt in range(ATTEMPTS):
            raw = self.command('webview_dump', 'shell', 'dumpsys', 'webviewupdate', empty=False)
            if not raw.strip() or 'DUMP TIMEOUT' in raw or 'SERVICE TIMEOUT' in raw:
                self.fail('webview_dump', 'verification_failed')
            atomic(self.webview, raw)
            self.mark('webview_verify', 'pending')
            result = self.run([sys.executable, str(Path(__file__).with_name('verify-webview.py')),
                               'diagnose', str(self.webview)])
            code = result.out.strip()
            if result.code == 0 and code == 'VERIFIED' and not result.err:
                break
            if result.code == 1 and not result.err and code == 'ACTIVE_MISSING' and attempt + 1 < ATTEMPTS:
                self.pause(2)
                self.offline()
                continue
            self.fail('webview_verify', 'timeout' if result.code == 124 else
                      code if result.code == 1 and not result.err and code in FAILURES
                      else 'verification_failed')
        self.mark('complete', 'verified')


def main():
    if len(sys.argv) != 4:
        return 1
    adb, webview, status = map(Path, sys.argv[1:])
    try:
        expected = Path(os.environ['ANDROID_HOME']).absolute() / 'platform-tools' / 'adb'
        if (adb.absolute() != expected or not adb.is_file() or not os.access(adb, os.X_OK)
                or any(p.is_symlink() for p in (adb, *adb.parents))
                or status.name != 'postboot-status.txt' or webview.name != 'webview.txt'
                or status.parent != webview.parent or not status.parent.is_dir()
                or any(p.is_symlink() for p in (status.parent, *status.parent.parents))
                or status.exists() or webview.exists() or status.is_symlink() or webview.is_symlink()):
            return 1
        Gate(adb, webview, status).execute()
        return 0
    except (Refused, KeyError, OSError):
        return 1


if __name__ == '__main__':
    sys.exit(main())

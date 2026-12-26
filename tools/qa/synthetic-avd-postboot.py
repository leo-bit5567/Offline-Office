#!/usr/bin/env python3
"""Fail-closed, bounded postboot gate for one fresh synthetic API35 AVD."""
import hashlib
import os
import stat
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
OFFLINE_ATTEMPTS = 10
AIRPLANE_ATTEMPTS = 10
OFFLINE_DETAIL_FIELDS = ("identity", "wifi_status", "wifi_setting", "mobile_setting", "sim_topology", "convergence", "observation", "seen_failures")
OFFLINE_PROBE_FIELDS = OFFLINE_DETAIL_FIELDS[:5]
RADIO_PROBE_FIELDS = OFFLINE_PROBE_FIELDS + ("airplane", "telephony", "network")
RADIO_DETAIL_FIELDS = RADIO_PROBE_FIELDS + ("legacy_state", "precise_inventory", "convergence", "observation")
RADIO_DUMP_MAX = 1048576
RADIO_DUMPS = {("shell", "dumpsys", "-t", "5", "telephony.registry"),
               ("shell", "dumpsys", "-t", "5", "connectivity")}
RADIO_PROOF = " mode=airplane_radio_isolated mobile_setting=setting_nonzero topology=singleton_modem wifi=disabled_setting_zero airplane=enabled telephony=powered_off_disconnected legacy=disconnected precise_inventory=empty network=framework_empty convergence=two_reads"
RADIO_UNKNOWN_PROOF = " mode=airplane_radio_isolated mobile_setting=setting_nonzero topology=singleton_modem wifi=disabled_setting_zero airplane=enabled telephony=powered_off_empty_precise_inventory legacy=initial_unknown_with_empty_precise_inventory precise_inventory=empty network=framework_empty convergence=two_reads"
LEGACY_STATES = {"-1":"unknown", "0":"disconnected", "1":"connecting", "2":"connected",
                 "3":"suspended", "4":"disconnecting", "5":"handover"}
MAX = 131072
PROVENANCE_CAP = 2.0
PROVENANCE_RESERVE = 15.0
USER_STATES = {x: x.lower() for x in ("BOOTING", "RUNNING_LOCKED", "RUNNING_UNLOCKING",
                                         "RUNNING_UNLOCKED", "STOPPING", "SHUTDOWN")}
FAILURES = {'ACTIVE_MISSING', 'ACTIVE_MALFORMED', 'ACTIVE_AMBIGUOUS',
            'VERSION_BELOW_MINIMUM', 'OUTPUT_LIMIT', 'DECODE_FAILED', 'INPUT_REFUSED'}


class Refused(Exception):
    pass


@dataclass
class Reply:
    code: int
    out: str
    err: str = ''


def invoke(argv, timeout=10, capture_limit=None):
    try:
        # Temporary file capture avoids an unbounded allocation by subprocess.PIPE.
        with tempfile.TemporaryFile() as out, tempfile.TemporaryFile() as err:
            p = subprocess.run(argv, stdout=out, stderr=err, timeout=timeout, check=False)
            cap = RADIO_DUMP_MAX if tuple(argv[3:]) in RADIO_DUMPS else MAX
            if capture_limit is not None:
                cap = min(cap, capture_limit)
            if out.tell() > cap or err.tell() > (MAX if capture_limit is None else cap):
                return Reply(1, '', 'limit')
            out.seek(0)
            err.seek(0)
            return Reply(p.returncode, out.read().decode('utf-8', 'strict'),
                         err.read().decode('utf-8', 'strict'))
    except subprocess.TimeoutExpired:
        return Reply(124, '')
    except (OSError, UnicodeError):
        return Reply(1, '', 'refused')


def invoke_observation(argv, timeout):
    return invoke(argv, timeout=timeout, capture_limit=512)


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
    def __init__(self, adb, webview, status, run=invoke, pause=time.sleep,
                 provenance_window=0, observe_run=invoke_observation, clock=time.monotonic):
        self.adb, self.webview, self.status = adb, webview, status
        self.run, self.pause = run, pause
        self.radio_isolated = False
        self.radio_legacy = None
        self.airplane_attempted = False
        self.clock, self.observe_run = clock, observe_run
        self.provenance_deadline = clock() + min(600, provenance_window)
        self.provenance = ({
            'precheck': 'not_checked', 'current_user': 'unknown', 'user_zero': 'unknown',
            'provisioned': 'invalid', 'recorded_initial_pair': 'not_attempted', 'recorded_replay': 'not_eligible',
            'first_recorded_initial_observation': 'not_checked', 'last_recorded_initial_observation': 'not_checked',
            'recorded_convergence': 'not_checked'
        } if provenance_window > 0 else None)

    def record(self, **fields):
        # Optional telemetry stays in memory through the original gate. Never
        # create a partial sidecar or perform I/O during its convergence loop.
        if self.provenance is not None:
            self.provenance.update(fields)

    def finalize_provenance(self):
        # Called only after genuine success or original Refused terminal mark.
        # No partial record on a hard timeout, host failure, or exhausted budget.
        end = self.provenance_deadline - PROVENANCE_RESERVE
        if self.provenance is None or self.clock() >= end:
            return
        fd = None
        try:
            fd = os.open(self.status, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
            with os.fdopen(fd, 'rb') as f:
                fd = None
                before = os.fstat(f.fileno())
                if not stat.S_ISREG(before.st_mode) or before.st_nlink != 1 or before.st_size > 512:
                    return
                raw = f.read(513)
                after = os.fstat(f.fileno())
            def identity(st):
                return (st.st_dev, st.st_ino, st.st_size, st.st_mtime_ns, st.st_ctime_ns)
            if (identity(before) != identity(after) or len(raw) != before.st_size
                    or not re.fullmatch(rb'[a-z_]+ (?!pending(?: |\n))[A-Za-z_]+[^\r\n]*\n', raw)
                    or self.clock() >= end):
                return
            # The digest is a private host receipt, not guest data or a public
            # report field. Exact same open FD snapshot is required at readout.
            binding = hashlib.sha256(repr(identity(before)).encode('ascii') + b'\0' + raw).hexdigest()
            content = 'record=terminal binding=' + binding + ' ' + ' '.join(k + '=' + v for k,v in self.provenance.items()) + '\n'
            if len(content) > 768:
                return
            sidecar = self.status.with_name('postboot-provenance.txt')
            # Exclusive publish within the private fresh work directory: do not
            # overwrite, read, or repair any preexisting sidecar, even a symlink.
            with tempfile.NamedTemporaryFile(dir=sidecar.parent, delete=False) as f:
                temp = Path(f.name)
                try:
                    f.write(content.encode('ascii'))
                    f.flush()
                    os.fsync(f.fileno())
                    if self.clock() < end:
                        os.link(temp, sidecar, follow_symlinks=False)
                finally:
                    temp.unlink(missing_ok=True)
        except (OSError, ValueError, UnicodeError):
            pass
        finally:
            if fd is not None:
                try:
                    os.close(fd)
                except OSError:
                    pass

    @staticmethod
    def exact_scalar(reply):
        if not Gate.clean(reply) or len(reply.out) > 128:
            return None
        # Do not accept duplicate lines, padding, or Unicode line separators.
        match = re.fullmatch(r'([^\r\n]+)\r?\n', reply.out)
        return match.group(1) if match else None

    def pre_setter_provenance(self):
        if self.provenance is None:
            return
        start = self.clock()
        end = min(start + PROVENANCE_CAP, self.provenance_deadline - PROVENANCE_RESERVE)
        if end - start < PROVENANCE_CAP:
            self.record(precheck='budget_skipped')
            return
        def probe(*args):
            remaining = end - self.clock()
            if remaining <= 0:
                raise TimeoutError()
            reply = self.observe_run([str(self.adb), '-s', SERIAL, *args], timeout=remaining)
            if self.clock() >= end:
                raise TimeoutError()
            return reply
        try:
            if self.identity_detail(probe) != 'verified':
                self.record(precheck='identity_unverified')
                return
            current = self.exact_scalar(probe('shell','am','get-current-user'))
            user = self.exact_scalar(probe('shell','am','get-started-user-state','0'))
            provisioned = self.exact_scalar(probe('shell','settings','get','global','device_provisioned'))
            if self.identity_detail(probe) != 'verified':
                self.record(precheck='identity_unverified')
                return
        except TimeoutError:
            self.record(precheck='budget_skipped')
            return
        except (OSError, UnicodeError):
            self.record(precheck='unavailable')
            return
        # Exact int syntax, no numeric user ID retained or emitted.
        current = ('zero' if current == '0' else 'other' if current is not None
                   and re.fullmatch(r'[1-9][0-9]{0,9}', current) and int(current) <= 2147483647
                   else 'unknown')
        user = 'not_started' if user == 'User is not started: 0' else USER_STATES.get(user, 'unknown')
        provisioned = {'0':'zero','1':'one','null':'null'}.get(provisioned,'invalid')
        self.record(precheck='observed', current_user=current, user_zero=user, provisioned=provisioned)

    def initial_commands(self):
        self.record(recorded_initial_pair='attempt_started')
        try:
            self.command('wifi_disable', 'shell', 'svc', 'wifi', 'disable')
            self.command('data_disable', 'shell', 'svc', 'data', 'disable')
        except Refused:
            self.record(recorded_initial_pair='attempt_failed')
            raise
        self.record(recorded_initial_pair='shell_pair_completed')

    def initial_observation(self, attempt, observation, convergence):
        fields = dict(last_recorded_initial_observation=observation, recorded_convergence=convergence)
        if attempt == 0:
            fields['first_recorded_initial_observation'] = observation
        self.record(**fields)

    def mark(self, stage, reason, details=None):
        # Only internally classified finite fields, never command output.
        if details is not None:
            fields = RADIO_DETAIL_FIELDS if stage == 'airplane_verify' else OFFLINE_DETAIL_FIELDS
            suffix = ' ' + ' '.join(k + '=' + details[k] for k in fields)
        elif self.radio_isolated:
            suffix = {"disconnected": RADIO_PROOF, "unknown": RADIO_UNKNOWN_PROOF}[self.radio_legacy]
        elif self.airplane_attempted and stage in ('airplane_enable', 'airplane_verify'):
            suffix = ' mode=airplane_attempt mobile_setting=setting_nonzero'
        else:
            suffix = ''
        atomic(self.status, stage + ' ' + reason + suffix + '\n')

    def adb_call(self, *args):
        return self.run([str(self.adb), '-s', SERIAL, *args])

    @staticmethod
    def clean(reply):
        return reply.code == 0 and not reply.err

    @staticmethod
    def reply_failure(reply):
        if reply.code == 124:
            return 'timeout'
        if not Gate.clean(reply):
            return 'command_failed'
        return None

    def identity_detail(self, call=None):
        call = self.adb_call if call is None else call
        for name, args, lines in [
            ('avd_name', ('emu', 'avd', 'name'), ['office-synthetic', 'OK']),
            ('device_state', ('get-state',), ['device']),
            ('boot_state', ('shell', 'getprop', 'sys.boot_completed'), ['1']),
            ('abi', ('shell', 'getprop', 'ro.product.cpu.abi'), ['x86_64']),
            ('sdk', ('shell', 'getprop', 'ro.build.version.sdk'), ['35']),
            ('display_size', ('shell', 'wm', 'size'), ['Physical size: 944x1890']),
            ('display_density', ('shell', 'wm', 'density'), ['Physical density: 420']),
        ]:
            reply = call(*args)
            failure = self.reply_failure(reply)
            if failure is not None:
                return name + '_' + failure
            if reply.out.splitlines() != lines:
                return name + '_mismatch'
        return 'verified'

    def identity(self):
        return self.identity_detail() == 'verified'

    def fail(self, stage, reason, details=None):
        self.mark(stage, reason, details)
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

    def command(self, stage, *args, empty=True, attempts=ATTEMPTS):
        self.mark(stage, 'pending')
        for attempt in range(attempts):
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
            if stage not in ('unlock', 'airplane_enable') and reply.code == 124:
                transient = True
            if stage == 'airplane_enable':
                transient = False
            if not transient or attempt + 1 == attempts:
                self.fail(stage, 'timeout' if reply.code == 124 else 'command_failed')
            self.pause(2)
        self.fail(stage, 'command_failed')

    @staticmethod
    def wifi_status_detail(reply):
        failure = Gate.reply_failure(reply)
        if failure is not None:
            return failure
        lines = [line.strip() for line in reply.out.splitlines()]
        states = [line for line in lines if line in ('Wifi is enabled', 'Wifi is disabled')]
        if not states:
            return 'status_missing'
        if len(states) != 1:
            return 'status_ambiguous'
        if states != ['Wifi is disabled']:
            return 'enabled'
        if any(line.startswith('Wifi is connected to ') for line in lines):
            return 'connected'
        return 'verified'

    @staticmethod
    def setting_detail(reply):
        failure = Gate.reply_failure(reply)
        if failure is not None:
            return failure
        lines = reply.out.splitlines()
        if lines == ['0']:
            return 'verified'
        if lines in ([], [''], ['null']):
            return 'setting_missing'
        if len(lines) == 1 and re.fullmatch(r'[1-9][0-9]{0,8}', lines[0]):
            return 'setting_nonzero'
        return 'setting_malformed'

    @staticmethod
    def sim_detail(reply):
        failure = Gate.reply_failure(reply)
        if failure is not None:
            return failure
        value = reply.out.strip()
        # The existing narrow singleton guard is preserved. An accepted empty
        # property is not positive proof of actual SIM count/effective APN state.
        if value in ('', 'ssss'):
            return 'verified'
        if value in ('dsds', 'dsda', 'tsts'):
            return 'multi_sim'
        return 'topology_unrecognized'

    @staticmethod
    def dump_lines(reply):
        failure = Gate.reply_failure(reply)
        if failure is not None:
            return failure, None
        raw = reply.out
        # Single-service dumpsys may exit 0 even when it printed DUMP TIMEOUT.
        # Do not keep raw output beyond these local bounded replies or report it.
        if (not raw.endswith('\n') or len(raw.encode('utf-8')) > RADIO_DUMP_MAX
                or any(c in raw for c in ('DUMP TIMEOUT', 'SERVICE TIMEOUT', 'Permission Denial',
                                          "Can't find service", 'Unable to get default service manager'))
                or any(ord(c) < 32 and c not in '\r\n\t' for c in raw)
                or '\r' in raw.replace('\r\n', '')):
            return 'dump_invalid', None
        lines = raw.replace('\r\n', '\n').split('\n')[:-1]
        if not lines or any(len(line) > 65536 for line in lines):
            return 'dump_invalid', None
        return None, lines

    @staticmethod
    def exact_section(lines, prefix, indent=0):
        # Match all occurrences regardless of indentation to reject duplicate or
        # detached headers rather than silently accepting a single valid one.
        found = [i for i,line in enumerate(lines) if line.lstrip().startswith(prefix)]
        if len(found) != 1 or not lines[found[0]].startswith(' '*indent + prefix):
            raise ValueError()
        return found[0]

    @staticmethod
    def airplane_detail(reply):
        failure = Gate.reply_failure(reply)
        if failure is not None:
            return failure
        if reply.out.splitlines() == ['enabled']:
            return 'verified'
        if reply.out.splitlines() == ['disabled']:
            return 'disabled'
        return 'status_invalid'

    @staticmethod
    def telephony_detail(reply):
        # Return only fixed status and observations, never raw IDs/APN records.
        def refused(reason):
            return reason, "not_checked", "not_checked"
        failure, lines = Gate.dump_lines(reply)
        if failure is not None:
            return refused(failure)
        try:
            start = Gate.exact_section(lines, 'last known state:')
            local = Gate.exact_section(lines, 'local logs:')
            listen = Gate.exact_section(lines, 'listen logs:')
            registrations = Gate.exact_section(lines, 'registrations: count=')
            # Determine active-modem cardinality before reading per-modem fields.
            phones = [line for line in lines if line.lstrip().startswith('Phone Id=')]
            if len(phones) > 1:
                return refused('multi_modem')
            if phones != ['  Phone Id=0'] or lines[start+1] != phones[0]:
                return refused('modem_unknown')
            cap = Gate.exact_section(lines, 'mPhoneCapability=', 2)
            power = Gate.exact_section(lines, 'mRadioPowerState=', 2)
            state = Gate.exact_section(lines, 'mServiceState=', 4)
            data = Gate.exact_section(lines, 'mDataConnectionState=', 4)
            if (start != 0 or lines[start] != 'last known state:'
                    or lines[local] != 'local logs:' or lines[listen] != 'listen logs:'
                    or not start < state < data < cap < power < local < listen < registrations):
                return refused('dump_invalid')
            # Known end of per-phone block and complete global section. No values
            # from subscription IDs or record payload are surfaced or persisted.
            end = Gate.exact_section(lines, 'mCarrierServiceState=', 4)
            globals_ = ['  mPhoneCapability=', '  mActiveDataSubId=', '  mRadioPowerState=',
                        '  mEmergencyNumberList=', '  mDefaultPhoneId=', '  mDefaultSubId=']
            if end + 1 != cap or local != cap + len(globals_) or any(
                    not lines[cap+i].startswith(prefix) for i,prefix in enumerate(globals_)):
                return refused('dump_invalid')
            if not all(line.startswith('    ') for line in lines[start+2:cap]):
                return refused('dump_invalid')
            match = re.fullmatch(r'registrations: count=(0|[1-9][0-9]{0,4})', lines[registrations])
            records = lines[registrations+1:]
            if (not match or len(records) != int(match.group(1))
                    or any(not re.fullmatch(r'  \{callingPackage=.*\}', record) for record in records)):
                return refused('dump_invalid')
            if lines[power] != '  mRadioPowerState=0':
                return refused('radio_not_off')
            if (lines[state].count('mVoiceRegState=') != 1 or lines[state].count('mDataRegState=') != 1
                    or not re.fullmatch(r'    mServiceState=\{mVoiceRegState=3\(POWER_OFF\), mDataRegState=3\(POWER_OFF\), mChannelNumber=.*\}', lines[state])):
                return refused('service_not_off')
            # AOSP API35 legacy cache starts DATA_UNKNOWN (-1) and summarizes
            # WWAN default Internet only. The precise cache retains every
            # non-disconnected (transport,APN) record and removes disconnected.
            # Exact empty ArrayMap is required even if legacy is disconnected.
            value = lines[data].removeprefix('    mDataConnectionState=')
            legacy = LEGACY_STATES.get(value, 'unrecognized')
            matches = [i for i,line in enumerate(lines)
                       if line.lstrip().startswith('mPreciseDataConnectionStates')]
            if not matches:
                precise = 'missing'
            elif len(matches) != 1:
                precise = 'ambiguous'
            else:
                at = matches[0]
                try:
                    before = Gate.exact_section(lines, 'mCallNetworkType=', 4)
                    after = Gate.exact_section(lines, 'mOutgoingCallEmergencyNumber=', 4)
                    if not (data < before == at-1 < at < after == at+1 < end < cap):
                        precise = 'malformed'
                    elif lines[at] == '    mPreciseDataConnectionStates={}':
                        precise = 'empty'
                    elif re.fullmatch(r'    mPreciseDataConnectionStates=\{.+\}', lines[at]):
                        precise = 'nonempty'
                    else:
                        precise = 'malformed'
                except ValueError:
                    precise = 'malformed'
            if legacy not in ('disconnected', 'unknown'):
                return 'data_not_disconnected', legacy, precise
            if precise != 'empty':
                return 'precise_not_empty', legacy, precise
            # UNKNOWN is not reported as DISCONNECTED. It is admissible only
            # in airplane_verify's full two-read radio+empty-framework proof.
            return 'verified', legacy, precise
        except (ValueError, IndexError):
            return refused('dump_invalid')

    @staticmethod
    def network_detail(reply):
        failure, lines = Gate.dump_lines(reply)
        if failure is not None:
            return failure
        try:
            headers = ('NetworkProviders for:', 'Active default network:',
                       'Current network preferences:', 'Current Networks:',
                       'Status for known UIDs:', 'Network Requests:', 'Network Offers:',
                       'Permission Monitor:', 'Legacy network activity:',
                       'Multicast routing supported:', 'Background firewall chain enabled:')
            indices = [Gate.exact_section(lines, prefix) for prefix in headers]
            if indices[0] != 0 or indices != sorted(set(indices)) or indices[-1] != len(lines)-1:
                return 'dump_invalid'
            for i in (0, 3, 4, 5, 6, 7, 8):
                if lines[indices[i]] != headers[i]:
                    return 'dump_invalid'
            if lines[indices[2]] not in ('Current network preferences:', 'Current network preferences: '):
                return 'dump_invalid'
            for i in (9,10):
                if lines[indices[i]] not in (headers[i]+' true', headers[i]+' false'):
                    return 'dump_invalid'
            if lines[indices[1]] != 'Active default network: none':
                return 'default_present' if re.fullmatch(r'Active default network: [0-9]{1,10}', lines[indices[1]]) else 'dump_invalid'
            # API35 dumpNetworks() emits all sorted registered NetworkAgentInfo, not
            # just default. Its positively delimited empty body must be blank only.
            body = lines[indices[3]+1:indices[4]]
            if not body or any(line.strip() for line in body):
                return 'agents_present' if any(line.strip() for line in body) else 'dump_invalid'
            return 'verified'
        except (ValueError, IndexError):
            return 'dump_invalid'

    def airplane_verify(self):
        self.radio_isolated = False
        self.radio_legacy = None
        self.mark('airplane_verify', 'pending')
        consecutive = 0
        previous_legacy = None
        unstable = False
        last_failed = None
        for attempt in range(AIRPLANE_ATTEMPTS):
            identity = self.identity_detail()
            if identity != 'verified':
                checks = dict.fromkeys(RADIO_PROBE_FIELDS + ('legacy_state','precise_inventory'), 'not_checked')
                checks.update(identity=identity, convergence='one_read' if consecutive else 'none', observation='identity_abort')
                self.fail('airplane_verify', 'verification_failed', checks)
            wifi = self.adb_call('shell', 'cmd', 'wifi', 'status')
            wifi_on = self.adb_call('shell', 'settings', 'get', 'global', 'wifi_on')
            data = self.adb_call('shell', 'settings', 'get', 'global', 'mobile_data')
            sim = self.adb_call('shell', 'getprop', 'persist.radio.multisim.config')
            airplane = self.adb_call('shell', 'cmd', 'connectivity', 'airplane-mode')
            telephony = self.adb_call('shell', 'dumpsys', '-t', '5', 'telephony.registry')
            network = self.adb_call('shell', 'dumpsys', '-t', '5', 'connectivity')
            telephony_result, legacy, precise = self.telephony_detail(telephony)
            checks = dict(identity=identity, wifi_status=self.wifi_status_detail(wifi),
                          wifi_setting=self.setting_detail(wifi_on), mobile_setting=self.setting_detail(data),
                          sim_topology=self.sim_detail(sim), airplane=self.airplane_detail(airplane),
                          telephony=telephony_result, network=self.network_detail(network),
                          legacy_state=legacy, precise_inventory=precise)
            # This separate mode explicitly does NOT require or claim preference=0.
            # Retain exact observed nonzero; a change/unknown refuses this mode.
            good = all(value == ('setting_nonzero' if k == 'mobile_setting' else 'verified')
                       for k,value in checks.items() if k in RADIO_PROBE_FIELDS)
            good = good and legacy in ('disconnected','unknown') and precise == 'empty'
            if good:
                unstable = bool(consecutive and previous_legacy != legacy)
                consecutive = consecutive + 1 if consecutive and previous_legacy == legacy else 1
                previous_legacy = legacy
                if consecutive == 2:
                    self.radio_legacy = legacy
                    self.radio_isolated = True
                    return
            else:
                consecutive = 0
                previous_legacy = None
                unstable = False
                last_failed = checks
            if attempt + 1 < AIRPLANE_ATTEMPTS:
                self.pause(2)
        details = dict(last_failed if consecutive and not unstable else checks)
        details.update(convergence='one_read' if consecutive else 'none',
                       observation='legacy_unstable' if unstable else 'previous_failure' if consecutive else 'last_attempt')
        reason = ('verification_failed' if consecutive else 'timeout' if 'timeout' in details.values()
                  else 'command_failed' if 'command_failed' in details.values() else 'verification_failed')
        self.fail('airplane_verify', reason, details)

    def offline(self, allow_airplane=False):
        self.mark('offline_verify', 'pending')
        reason = 'verification_failed'
        consecutive = 0
        last_failed = None
        seen_failures = set()
        sole_nonzero = 0
        # Only this initial startup path may repeat the pair. Never replay
        # during WebView re-verification, after any successful read, or after
        # any ambiguous, unsupported, or unsuccessful probe.
        reassert_allowed = allow_airplane
        on_streak = 0
        for attempt in range(OFFLINE_ATTEMPTS):
            identity = self.identity_detail()
            if identity != 'verified':
                seen_failures.add('identity')
                details = dict(identity=identity, wifi_status='not_checked',
                               wifi_setting='not_checked', mobile_setting='not_checked',
                               sim_topology='not_checked', convergence='one_read' if consecutive else 'none',
                               observation='identity_abort',
                               seen_failures=','.join(k for k in OFFLINE_PROBE_FIELDS if k in seen_failures))
                if allow_airplane:
                    self.initial_observation(attempt, 'identity_abort', 'one_read' if consecutive else 'none')
                # Preserve the original identity gate and top-level failure reason.
                self.fail('offline_verify', 'verification_failed', details)
            wifi = self.adb_call('shell', 'cmd', 'wifi', 'status')
            wifi_on = self.adb_call('shell', 'settings', 'get', 'global', 'wifi_on')
            data = self.adb_call('shell', 'settings', 'get', 'global', 'mobile_data')
            sim = self.adb_call('shell', 'getprop', 'persist.radio.multisim.config')
            checks = dict(identity=identity, wifi_status=self.wifi_status_detail(wifi),
                          wifi_setting=self.setting_detail(wifi_on),
                          mobile_setting=self.setting_detail(data),
                          sim_topology=self.sim_detail(sim))
            if all(value == ('setting_nonzero' if k == 'mobile_setting' else 'verified') for k,value in checks.items()):
                sole_nonzero += 1
            # Exact existing success predicates; two consecutive valid
            # observations are still mandatory. AOSP API35 svc.sh uses
            # set-wifi-enabled disabled / phone data disable. The shell
            # handlers discard the service boolean, and enable/disable can
            # be queued before the real Wi-Fi/telephony state changes. Only
            # the documented, coherent ON state (WIFI_ENABLED=1, MOBILE_DATA=1)
            # may authorize one bounded replay; a nonzero/unknown setting
            # by itself is not evidence for this path.
            # A status/setting contradiction is an incoherent observation,
            # even if each field independently looks documented. Permanently
            # disqualify replay rather than treating it as transition evidence.
            wifi_pair = (checks['wifi_status'], tuple(wifi_on.out.splitlines()))
            known = (self.clean(wifi_on) and wifi_pair in (('enabled', ('1',)), ('verified', ('0',)))
                     and self.clean(data) and data.out.splitlines() in (['0'], ['1'])
                     and checks['sim_topology'] == 'verified')
            all_on = (known and checks['wifi_status'] == 'enabled'
                      and wifi_on.out.splitlines() == ['1'] and data.out.splitlines() == ['1'])
            good = all(value == 'verified' for value in checks.values())
            if not known or good:
                reassert_allowed = False
            on_streak = on_streak + 1 if reassert_allowed and all_on else 0
            if allow_airplane:
                observed = 'both_off' if good else 'both_on' if all_on else 'mixed' if known else 'unknown'
                convergence = ('two_reads' if consecutive else 'one_read') if good else 'none'
                self.initial_observation(attempt, observed, convergence)
            if good:
                consecutive += 1
                if consecutive == 2:
                    return
            else:
                consecutive = 0
                last_failed = checks
                seen_failures.update(k for k,v in checks.items() if v != 'verified')
            replies = (wifi, wifi_on, data, sim)
            if any(r.code == 124 for r in replies):
                reason = 'timeout'
            elif any(not self.clean(r) for r in replies):
                reason = 'command_failed'
            else:
                reason = 'verification_failed'
            # Leave at least two original poll slots to demonstrate
            # convergence. Preserve the full observation history and budget;
            # do not restart the poll, authorize airplane fallback, reinject
            # unlock, write settings, or retry an unsuccessful replay command.
            if reassert_allowed and on_streak == 2 and attempt + 2 < OFFLINE_ATTEMPTS:
                reassert_allowed = False
                # command() revalidates exact synthetic identity before EACH
                # action; attempts=1 makes failure/timeout terminal.
                self.record(recorded_replay='attempt_started')
                try:
                    self.command('wifi_disable', 'shell', 'svc', 'wifi', 'disable', attempts=1)
                    self.command('data_disable', 'shell', 'svc', 'data', 'disable', attempts=1)
                except Refused:
                    self.record(recorded_replay='attempt_failed')
                    raise
                self.record(recorded_replay='shell_pair_completed')
                self.mark('offline_verify', 'pending')
            if attempt + 1 < OFFLINE_ATTEMPTS:
                self.pause(2)
        # No fallback for any other failed/unreadable/ambiguous sample. Do not
        # weaken the original path or claim the nonzero preference changed.
        if allow_airplane and sole_nonzero == OFFLINE_ATTEMPTS:
            self.airplane_attempted = True
            self.command('airplane_enable', 'shell', 'cmd', 'connectivity', 'airplane-mode', 'enable')
            self.airplane_verify()
            return
        # When the final read passed but did not converge twice, show the most
        # recent failed vector explicitly as previous_failure, not final values.
        details = dict(last_failed if consecutive else checks)
        details.update(convergence='one_read' if consecutive else 'none',
                       observation='previous_failure' if consecutive else 'last_attempt',
                       seen_failures=','.join(k for k in OFFLINE_PROBE_FIELDS if k in seen_failures))
        self.fail('offline_verify', reason, details)

    def execute(self):
        try:
            self.execute_gate()
        except Refused:
            self.finalize_provenance()
            raise
        self.finalize_provenance()

    def execute_gate(self):
        self.ready()
        self.pre_setter_provenance()
        self.command('unlock', 'shell', 'input', 'keyevent', '82')
        self.initial_commands()
        self.offline(allow_airplane=True)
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
                if self.airplane_attempted:
                    self.airplane_verify()
                else:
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
        # Only the native runner supplies the remaining existing work window.
        # No cap is extended; malformed/short budgets simply omit observation.
        raw = os.environ.get('QA_NATIVE_POSTBOOT_PROVENANCE_WINDOW', '')
        window = min(600, int(raw)) if re.fullmatch(r'[1-9][0-9]{0,3}', raw) else 0
        sidecar = status.with_name('postboot-provenance.txt')
        if sidecar.exists() or sidecar.is_symlink():
            window = 0
        Gate(adb, webview, status, provenance_window=window).execute()
        return 0
    except (Refused, KeyError, OSError):
        return 1


if __name__ == '__main__':
    sys.exit(main())

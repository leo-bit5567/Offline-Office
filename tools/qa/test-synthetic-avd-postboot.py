#!/usr/bin/env python3
"""Mocked host-only tests; no adb, emulator or network."""
import importlib.util
import os
import subprocess
from pathlib import Path
import sys
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('postboot', Path(__file__).with_name('synthetic-avd-postboot.py'))
m = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = m
spec.loader.exec_module(m)
r_spec = importlib.util.spec_from_file_location('postboot_report', Path(__file__).with_name('report-postboot-status.py'))
report = importlib.util.module_from_spec(r_spec)
r_spec.loader.exec_module(report)


BASE = {
    ('emu','avd','name'): 'office-synthetic\nOK\n',
    ('get-state',): 'device\n',
    ('shell','getprop','sys.boot_completed'): '1\n',
    ('shell','getprop','ro.product.cpu.abi'): 'x86_64\n',
    ('shell','getprop','ro.build.version.sdk'): '35\n',
    ('shell','wm','size'): 'Physical size: 944x1890\n',
    ('shell','wm','density'): 'Physical density: 420\n',
    ('shell','cmd','-l'): 'Currently running services:\n' + '\n'.join('  '+x for x in sorted(m.SERVICES))+'\n',
    ('shell','am','get-current-user'): '0\n',
    ('shell','am','get-started-user-state','0'): 'RUNNING_UNLOCKED\n',
    ('shell','settings','get','global','device_provisioned'): '1\n',
    ('shell','input','keyevent','82'): '',
    ('shell','svc','wifi','disable'): '',
    ('shell','svc','data','disable'): '',
    ('shell','cmd','wifi','status'): 'Wifi is disabled\nWifi is not connected\n',
    ('shell','settings','get','global','mobile_data'): '0\n',
    ('shell','settings','get','global','wifi_on'): '0\n',
    ('shell','getprop','persist.radio.multisim.config'): '\n',
    ('shell','dumpsys','webviewupdate'): 'Current WebView package (name, version): (com.google.android.webview, 125.0.1.1)\n',
}
TELEPHONY = """last known state:
  Phone Id=0
    mCallState=0
    mServiceState={mVoiceRegState=3(POWER_OFF), mDataRegState=3(POWER_OFF), mChannelNumber=-1, other=PRIVATE_SERVICE}
    mUserMobileDataState= true
    mDataConnectionState=0
    mCallNetworkType=0
    mPreciseDataConnectionStates={}
    mOutgoingCallEmergencyNumber=null
    mIsDataEnabled=true
    mCarrierServiceState=<package=PRIVATE_PACKAGE, uid=123>
  mPhoneCapability=PRIVATE_CAPABILITY
  mActiveDataSubId=-1
  mRadioPowerState=0
  mEmergencyNumberList=PRIVATE_NUMBERS
  mDefaultPhoneId=-1
  mDefaultSubId=-1
local logs:
  PRIVATE_LOG
listen logs:
  PRIVATE_LISTEN
registrations: count=1
  {callingPackage=PRIVATE_REGISTRATION callerUid=123 binder=private}
"""
TELEPHONY_UNKNOWN = TELEPHONY.replace('mDataConnectionState=0','mDataConnectionState=-1')
NETWORK = """NetworkProviders for:
  1: PRIVATE_PROVIDER

Active default network: none

Current network preferences:\x20

Current Networks:

Status for known UIDs:
  UID=123 blockedReasons=0
Network Requests:
  PRIVATE_REQUEST
Network Offers:
  PRIVATE_OFFER
Permission Monitor:
  PRIVATE_MONITOR
Legacy network activity:
  PRIVATE_ACTIVITY
Multicast routing supported: false
Background firewall chain enabled: true
"""
AIRPLANE_SET = ('shell','cmd','connectivity','airplane-mode','enable')
AIRPLANE_GET = ('shell','cmd','connectivity','airplane-mode')
TELEPHONY_GET = ('shell','dumpsys','-t','5','telephony.registry')
NETWORK_GET = ('shell','dumpsys','-t','5','connectivity')
DATA_GET = ('shell','settings','get','global','mobile_data')
BASE.update({AIRPLANE_SET:'',AIRPLANE_GET:'enabled\n',TELEPHONY_GET:TELEPHONY,NETWORK_GET:NETWORK})
MUTATIONS = [('shell','input','keyevent','82'), ('shell','svc','wifi','disable'), ('shell','svc','data','disable')]


class GateTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.calls, self.responses, self.pauses = [], {}, []
        self.classifier = m.Reply(0,'VERIFIED\n')
        self.gate = m.Gate(Path('/mock/adb'), self.root/'webview.txt',
                           self.root/'postboot-status.txt', self.mock, self.pauses.append)

    def mock(self, argv):
        if argv[0] == sys.executable:
            self.calls.append(('parser',))
            if self.responses.get(('parser',)):return self.responses[('parser',)].pop(0)
            return self.classifier
        self.assertEqual(argv[:3], ['/mock/adb','-s','emulator-5554'])
        key = tuple(argv[3:])
        self.calls.append(key)
        if self.responses.get(key):
            return self.responses[key].pop(0)
        return m.Reply(0, BASE[key])

    def status(self, value):
        self.assertEqual(self.gate.status.read_text(), value+'\n')

    def refusal(self, stage, reason):
        with self.assertRaises(m.Refused):
            self.gate.execute()
        got_stage, got_reason, details = report.read_details(self.gate.status)
        self.assertEqual((got_stage,got_reason),(stage,reason))
        if stage in ('offline_verify','airplane_verify'):
            self.assertIsNotNone(details)
            return details
        if stage == 'airplane_enable':
            self.assertEqual(details,{'mode':'airplane_attempt','mobile_setting':'setting_nonzero'})
        else:
            self.assertIsNone(details)
            self.status(stage+' '+reason)

    def test_success(self):
        self.gate.execute()
        self.status('complete verified')
        self.assertEqual([x for x in self.calls if x in MUTATIONS], MUTATIONS)
        self.assertEqual(self.gate.webview.read_text(), BASE[('shell','dumpsys','webviewupdate')])

    def test_wrong_device(self):
        self.responses[('emu','avd','name')] = [m.Reply(0,'another\nOK\n')]
        self.refusal('readiness','verification_failed')
        self.assertFalse(any(x in MUTATIONS for x in self.calls))

    def test_override_display(self):
        self.responses[('shell','wm','density')] = [m.Reply(0,'Physical density: 420\nOverride density: 420\n')]
        self.refusal('readiness','verification_failed')

    def test_services_become_ready(self):
        self.responses[('shell','cmd','-l')] = [m.Reply(0,'Currently running services:\n input\n')]
        self.gate.execute()
        self.status('complete verified')
        self.assertEqual(self.pauses, [2, 2])

    def test_service_never_ready(self):
        self.responses[('shell','cmd','-l')] = [m.Reply(0,'Currently running services:\n input\n')]*m.READINESS_ATTEMPTS
        self.refusal('readiness','verification_failed')
        self.assertFalse(any(x in MUTATIONS for x in self.calls))

    def test_documented_status20_retry(self):
        self.responses[MUTATIONS[1]] = [m.Reply(20,'',"cmd: Can't find service: wifi\n")]
        self.gate.execute()
        self.status('complete verified')
        self.assertEqual(self.calls.count(MUTATIONS[1]), 2)

    def test_unknown_status20_refusal(self):
        self.responses[MUTATIONS[1]] = [m.Reply(20,'','unknown')]
        self.refusal('wifi_disable','command_failed')
        self.assertEqual(self.calls.count(MUTATIONS[1]), 1)
        self.assertNotIn(MUTATIONS[2],self.calls)

    def test_command_timeout_bounded(self):
        self.responses[MUTATIONS[2]] = [m.Reply(124,'')]*3
        self.refusal('data_disable','timeout')
        self.assertEqual(self.calls.count(MUTATIONS[2]),3)

    def test_unlock_timeout_not_reinjected(self):
        self.responses[MUTATIONS[0]] = [m.Reply(124,'')]
        self.refusal('unlock','timeout')
        self.assertEqual(self.calls.count(MUTATIONS[0]),1)

    WIFI_GET = ('shell','cmd','wifi','status')
    WIFI_ON_GET = ('shell','settings','get','global','wifi_on')
    IDENTITY = [('emu','avd','name'),('get-state',),('shell','getprop','sys.boot_completed'),
                ('shell','getprop','ro.product.cpu.abi'),('shell','getprop','ro.build.version.sdk'),
                ('shell','wm','size'),('shell','wm','density')]

    def full_on(self, count):
        self.responses[self.WIFI_GET]=[m.Reply(0,'Wifi is enabled\n')]*count
        self.responses[self.WIFI_ON_GET]=[m.Reply(0,'1\n')]*count
        self.responses[DATA_GET]=[m.Reply(0,'1\n')]*count

    def writes(self):
        return [x for x in self.calls if x in MUTATIONS+[AIRPLANE_SET]]

    def assert_identity_before_writes(self):
        for i,key in enumerate(self.calls):
            if key in MUTATIONS+[AIRPLANE_SET]:
                self.assertEqual(self.calls[i-len(self.IDENTITY):i],self.IDENTITY)

    def test_exact_two_all_on_samples_authorize_one_reassert_and_two_fresh_zero_reads(self):
        self.full_on(2)
        self.gate.execute();self.status('complete verified')
        self.assertEqual(self.writes(),MUTATIONS+MUTATIONS[1:])
        self.assertEqual(self.calls.count(self.WIFI_GET),4)
        self.assertEqual(self.calls.count(DATA_GET),4)
        self.assert_identity_before_writes()
        # Repeat is after two independent full read vectors, not a command
        # status signal or one speculative pre-boot write.
        second_wifi=[i for i,x in enumerate(self.calls) if x==MUTATIONS[1]][1]
        self.assertEqual(self.calls[:second_wifi].count(self.WIFI_GET),2)
        self.assertEqual(self.calls[:second_wifi].count(DATA_GET),2)
        self.assertEqual(self.calls[second_wifi:].count(self.WIFI_GET),2)
        self.assertNotIn(AIRPLANE_SET,self.calls)

    def test_ineffective_reassert_never_repeats_or_enters_webview_or_airplane(self):
        self.full_on(m.OFFLINE_ATTEMPTS)
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS+MUTATIONS[1:])
        self.assertEqual(self.calls.count(self.WIFI_GET),m.OFFLINE_ATTEMPTS)
        self.assertEqual((d['wifi_status'],d['wifi_setting'],d['mobile_setting'],d['sim_topology'],d['convergence']),('enabled','setting_nonzero','setting_nonzero','verified','none'))
        self.assertEqual(d['seen_failures'],'wifi_status,wifi_setting,mobile_setting')
        self.assertFalse(self.gate.webview.exists());self.assertNotIn(('parser',),self.calls)
        self.assert_identity_before_writes()

    def test_replay_does_not_reset_poll_budget_or_allow_one_final_good_read(self):
        self.full_on(m.OFFLINE_ATTEMPTS-1)
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS+MUTATIONS[1:])
        self.assertEqual(self.calls.count(self.WIFI_GET),m.OFFLINE_ATTEMPTS)
        self.assertEqual((d['convergence'],d['observation']),('one_read','previous_failure'))
        self.assertFalse(self.gate.webview.exists())

    def test_no_late_reassert_without_two_remaining_read_slots(self):
        self.full_on(m.OFFLINE_ATTEMPTS)
        # Earlier coherent OFF Wi-Fi + user data ON is a known state, not
        # an ambiguity that could mask the actual two-remaining-slots control.
        self.responses[self.WIFI_GET]=[m.Reply(0,BASE[self.WIFI_GET])]*(m.OFFLINE_ATTEMPTS-2)+[m.Reply(0,'Wifi is enabled\n')]*2
        self.responses[self.WIFI_ON_GET]=[m.Reply(0,'0\n')]*(m.OFFLINE_ATTEMPTS-2)+[m.Reply(0,'1\n')]*2
        self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS)
        self.assertEqual(self.calls.count(self.WIFI_GET),m.OFFLINE_ATTEMPTS)

    def test_all_on_samples_must_be_consecutive(self):
        self.full_on(m.OFFLINE_ATTEMPTS)
        self.responses[self.WIFI_GET]=[m.Reply(0,'Wifi is enabled\n' if i%2==0 else BASE[self.WIFI_GET]) for i in range(m.OFFLINE_ATTEMPTS)]
        self.responses[self.WIFI_ON_GET]=[m.Reply(0,'1\n' if i%2==0 else '0\n') for i in range(m.OFFLINE_ATTEMPTS)]
        self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS)

    def test_reassert_cannot_create_airplane_fallback_eligibility(self):
        self.full_on(2)
        self.responses[DATA_GET]=[m.Reply(0,'1\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS+MUTATIONS[1:])
        self.assertEqual((d['wifi_status'],d['wifi_setting'],d['mobile_setting']),('verified','verified','setting_nonzero'))
        self.assertEqual(d['seen_failures'],'wifi_status,wifi_setting,mobile_setting')
        self.assertNotIn(AIRPLANE_SET,self.calls)
        self.assertFalse(self.gate.webview.exists())

    def test_no_reassert_after_one_successful_observation(self):
        for key in (self.WIFI_GET,self.WIFI_ON_GET,DATA_GET):
            self.responses[key]=[m.Reply(0,BASE[key])]+[m.Reply(0,'Wifi is enabled\n' if key==self.WIFI_GET else '1\n')]*(m.OFFLINE_ATTEMPTS-1)
        self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS)

    def test_incoherent_wifi_pair_permanently_disqualifies_reassert(self):
        # Both directional contradictions must refuse replay, even after
        # subsequent consecutive fully coherent all-ON observations.
        for status,raw in (('Wifi is enabled\n','0\n'),(BASE[self.WIFI_GET],'1\n')):
            with self.subTest(status=status,raw=raw):
                self.responses.clear();self.calls.clear();self.pauses.clear()
                self.full_on(m.OFFLINE_ATTEMPTS)
                self.responses[self.WIFI_GET][0]=m.Reply(0,status)
                self.responses[self.WIFI_ON_GET][0]=m.Reply(0,raw)
                d=self.refusal('offline_verify','verification_failed')
                self.assertEqual(self.writes(),MUTATIONS)
                self.assertEqual(self.calls.count(self.WIFI_GET),m.OFFLINE_ATTEMPTS)
                self.assertEqual(d['convergence'],'none')
                self.assertFalse(self.gate.webview.exists())

    def test_no_reassert_after_ambiguous_unsupported_or_failed_probe(self):
        cases=[(self.WIFI_GET,m.Reply(0,'Wifi is enabled\nWifi is disabled\n')),
               (self.WIFI_GET,m.Reply(124,'')),(self.WIFI_GET,m.Reply(1,'PRIVATE','PRIVATE')),
               (self.WIFI_ON_GET,m.Reply(0,'2\n')),(self.WIFI_ON_GET,m.Reply(0,'3\n')),
               (DATA_GET,m.Reply(0,'2\n')),(DATA_GET,m.Reply(0,'null\n')),
               (('shell','getprop','persist.radio.multisim.config'),m.Reply(0,'dsds\n'))]
        for key,reply in cases:
            with self.subTest(key=key,reply=reply):
                self.responses.clear();self.calls.clear();self.pauses.clear()
                self.full_on(m.OFFLINE_ATTEMPTS)
                if key in self.responses:self.responses[key][0]=reply
                else:self.responses[key]=[reply]
                self.refusal('offline_verify','verification_failed')
                self.assertEqual(self.writes(),MUTATIONS)
                self.assertFalse(self.gate.webview.exists())

    def test_identity_change_before_or_between_reassert_commands_refuses(self):
        for stage,extra in (('wifi_disable',[]),('data_disable',[MUTATIONS[1]])):
            with self.subTest(stage=stage):
                self.responses.clear();self.calls.clear();self.pauses.clear();self.full_on(2)
                self.responses[self.IDENTITY[0]]=[m.Reply(0,BASE[self.IDENTITY[0]])]*(6+len(extra))+[m.Reply(0,'other-emulator\nOK\n')]
                self.refusal(stage,'verification_failed')
                self.assertEqual(self.writes(),MUTATIONS+extra)
                self.assertFalse(self.gate.webview.exists())

    def test_reassert_timeout_documented_status20_or_output_failure_never_retries(self):
        for key,stage in ((MUTATIONS[1],'wifi_disable'),(MUTATIONS[2],'data_disable')):
            for reply,reason in ((m.Reply(124,''),'timeout'),(m.Reply(20,'',"cmd: Can't find service: wifi\n"),'command_failed'),(m.Reply(0,'PRIVATE_UNEXPECTED_OUTPUT'),'command_failed')):
                with self.subTest(stage=stage,reason=reason):
                    self.responses.clear();self.calls.clear();self.pauses.clear();self.full_on(2)
                    self.responses[key]=[m.Reply(0,''),reply]
                    self.refusal(stage,reason)
                    self.assertEqual(self.calls.count(key),2)
                    self.assertEqual(self.writes(),MUTATIONS+([MUTATIONS[1]] if key==MUTATIONS[1] else MUTATIONS[1:]))
                    self.assertFalse(self.gate.webview.exists())
                    self.assert_identity_before_writes()

    def test_webview_reverification_path_cannot_reassert(self):
        self.responses[('parser',)]=[m.Reply(1,'ACTIVE_MISSING\n')]
        for key in (self.WIFI_GET,self.WIFI_ON_GET,DATA_GET):
            self.responses[key]=[m.Reply(0,BASE[key])]*2+[m.Reply(0,'Wifi is enabled\n' if key==self.WIFI_GET else '1\n')]*m.OFFLINE_ATTEMPTS
        self.refusal('offline_verify','verification_failed')
        self.assertEqual(self.writes(),MUTATIONS)
        self.assertEqual(self.calls.count(self.WIFI_GET),2+m.OFFLINE_ATTEMPTS)

    PROBES = [('shell','am','get-current-user'),('shell','am','get-started-user-state','0'),
              ('shell','settings','get','global','device_provisioned')]

    def enable_provenance(self, responses=None, window=600, latency=0.01):
        self.optional_calls=[];self.optional_timeouts=[];self.now=0.0
        (self.root/'postboot-provenance.txt').unlink(missing_ok=True)
        replies=responses or {}
        def observer(argv, timeout):
            self.assertEqual(argv[:3], ['/mock/adb','-s','emulator-5554'])
            key=tuple(argv[3:]);self.optional_calls.append(key);self.optional_timeouts.append(timeout)
            self.assertIn(key,self.IDENTITY+self.PROBES)
            self.assertGreater(timeout,0);self.assertLessEqual(timeout,m.PROVENANCE_CAP)
            self.now+=latency
            return replies.get(key,[m.Reply(0,BASE[key])]).pop(0) if key in replies else m.Reply(0,BASE[key])
        self.gate=m.Gate(Path('/mock/adb'),self.root/'webview.txt',self.root/'postboot-status.txt',
                         self.mock,self.pauses.append,window,observer,lambda:self.now)

    def provenance(self):
        return report.read_provenance(self.root/'postboot-provenance.txt',report.read_status(self.gate.status,bind=True)[1])

    def test_optional_provenance_exact_and_baseline_transport_unchanged(self):
        self.gate.execute();baseline=self.calls[:]
        self.assertFalse((self.root/'postboot-provenance.txt').exists())
        self.calls.clear();self.enable_provenance()
        self.gate.execute()
        self.assertEqual(self.calls,baseline)
        self.assertEqual(self.optional_calls,self.IDENTITY+self.PROBES+self.IDENTITY)
        self.assertEqual(self.writes(),MUTATIONS)
        self.assertEqual(self.provenance(),dict(precheck='observed',current_user='zero',user_zero='running_unlocked',
            provisioned='one',recorded_initial_pair='shell_pair_completed',recorded_replay='not_eligible',first_recorded_initial_observation='both_off',
            last_recorded_initial_observation='both_off',recorded_convergence='two_reads'))

    def test_optional_read_exact_scalar_enum_closed_and_no_raw(self):
        for current,user,provision,want in [
            (m.Reply(0,'1987654\n'),m.Reply(0,'User is not started: 0\n'),m.Reply(0,'null\n'),('other','not_started','null')),
            (m.Reply(0,'0\n0\n'),m.Reply(0,'RUNNING_LOCKED\nRUNNING_LOCKED\n'),m.Reply(0,'1\n0\n'),('unknown','unknown','invalid')),
            (m.Reply(0,'2147483648\n'),m.Reply(0,'PRIVATE_ACCOUNT\n'),m.Reply(0,'PRIVATE_DATA\n'),('unknown','unknown','invalid')),
            (m.Reply(124,'0\n'),m.Reply(0,'RUNNING_LOCKED\n','PRIVATE'),m.Reply(0,'1\n','PRIVATE'),('unknown','unknown','invalid')),
            (m.Reply(0,' 0\n'),m.Reply(0,'RUNNING_UNLOCKED '),m.Reply(0,'١\n'),('unknown','unknown','invalid')),
            (m.Reply(0,'0'),m.Reply(0,'RUNNING_UNLOCKED'),m.Reply(0,'1'),('unknown','unknown','invalid')),
            (m.Reply(0,'0\r'),m.Reply(0,'RUNNING_UNLOCKED\r'),m.Reply(0,'1\r'),('unknown','unknown','invalid')),
            (m.Reply(0,'0\r\n'),m.Reply(0,'RUNNING_UNLOCKED\r\n'),m.Reply(0,'1\r\n'),('zero','running_unlocked','one')),
        ]:
            with self.subTest(want=want):
                self.calls.clear();self.enable_provenance(dict(zip(self.PROBES,([current],[user],[provision]))))
                self.gate.execute();p=self.provenance()
                self.assertEqual((p['current_user'],p['user_zero'],p['provisioned']),want)
                raw=(self.root/'postboot-provenance.txt').read_text()
                for secret in ('1987654','PRIVATE','2147483648'):self.assertNotIn(secret,raw)
                self.assertEqual(self.writes(),MUTATIONS)
        for state in m.USER_STATES:
            self.enable_provenance({self.PROBES[1]:[m.Reply(0,state+'\n')]})
            self.gate.pre_setter_provenance();self.assertEqual(self.gate.provenance['user_zero'],state.lower())
            self.assertFalse((self.root/'postboot-provenance.txt').exists())

    def test_optional_budget_and_stale_identity_do_not_change_gate(self):
        cases=[(dict(window=16),'budget_skipped',0),
               (dict(latency=0.6),'budget_skipped',4),
               (dict(responses={self.IDENTITY[0]:[m.Reply(0,'other\nOK\n')]}),'identity_unverified',1),
               (dict(responses={self.IDENTITY[0]:[m.Reply(0,BASE[self.IDENTITY[0]]),m.Reply(0,'other\nOK\n')]}),'identity_unverified',11)]
        for args,reason,count in cases:
            with self.subTest(reason=reason,count=count):
                self.calls.clear();self.enable_provenance(**args);self.gate.execute()
                self.assertEqual(len(self.optional_calls),count)
                p=self.provenance();self.assertEqual(p['precheck'],reason)
                self.assertEqual((p['current_user'],p['user_zero'],p['provisioned']),('unknown','unknown','invalid'))
                self.assertEqual(p['recorded_convergence'],'two_reads')
                self.assertEqual(self.writes(),MUTATIONS);self.assert_identity_before_writes()

    def test_provenance_replay_never_changes_eligibility_or_poll_count(self):
        for count,expected,final in ((2,'complete','two_reads'),(9,'offline_verify','one_read'),(10,'offline_verify','none')):
            with self.subTest(count=count):
                self.calls.clear();self.responses.clear();self.full_on(count);self.enable_provenance()
                if expected=='complete':self.gate.execute()
                else:self.refusal(expected,'verification_failed')
                p=self.provenance();self.assertEqual(p['recorded_replay'],'shell_pair_completed');self.assertEqual(p['recorded_convergence'],final)
                self.assertEqual(p['first_recorded_initial_observation'],'both_on')
                self.assertEqual(self.calls.count(self.WIFI_GET),4 if count==2 else 10)
                self.assertEqual(self.writes(),MUTATIONS+MUTATIONS[1:]);self.assert_identity_before_writes()
        for variant in ('unknown','late','successful','recheck'):
            with self.subTest(variant=variant):
                self.calls.clear();self.responses.clear();self.full_on(10);self.enable_provenance()
                if variant=='unknown':self.responses[self.WIFI_ON_GET][0]=m.Reply(0,'2\n')
                elif variant=='late':
                    self.responses[self.WIFI_GET]=[m.Reply(0,BASE[self.WIFI_GET])]*8+self.responses[self.WIFI_GET][:2]
                    self.responses[self.WIFI_ON_GET]=[m.Reply(0,'0\n')]*8+self.responses[self.WIFI_ON_GET][:2]
                elif variant=='successful':
                    for key in (self.WIFI_GET,self.WIFI_ON_GET,DATA_GET):self.responses[key][0]=m.Reply(0,BASE[key])
                elif variant=='recheck':
                    self.responses[('parser',)]=[m.Reply(1,'ACTIVE_MISSING\n')]
                    for key in (self.WIFI_GET,self.WIFI_ON_GET,DATA_GET):self.responses[key]=[m.Reply(0,BASE[key])]*2+self.responses[key]
                self.refusal('offline_verify','verification_failed')
                p=self.provenance();self.assertEqual(p['recorded_replay'],'not_eligible')
                self.assertEqual(self.writes(),MUTATIONS)
                self.assertEqual(self.calls.count(self.WIFI_GET),12 if variant=='recheck' else 10)

    def test_provenance_initial_and_replay_failed_no_write_retry(self):
        for initial in (True,False):
            self.calls.clear();self.responses.clear();self.enable_provenance()
            if initial:self.responses[MUTATIONS[1]]=[m.Reply(0,'PRIVATE')]
            else:
                self.full_on(2);self.responses[MUTATIONS[1]]=[m.Reply(0,''),m.Reply(124,'')]
            self.refusal('wifi_disable','command_failed' if initial else 'timeout')
            p=self.provenance();self.assertEqual(p['recorded_initial_pair'],'attempt_failed' if initial else 'shell_pair_completed')
            self.assertEqual(p['recorded_replay'],'not_eligible' if initial else 'attempt_failed')
            self.assertEqual(self.writes(),MUTATIONS[:2] if initial else MUTATIONS+[MUTATIONS[1]])

    def test_optional_subprocess_cap_and_late_budget(self):
        import time
        start=time.monotonic()
        timed=m.invoke_observation([sys.executable,'-c','import time; time.sleep(5)'],timeout=0.05)
        self.assertEqual((timed.code,timed.out),(124,''))
        self.assertLess(time.monotonic()-start,2)
        large=m.invoke_observation([sys.executable,'-c','print("PRIVATE"*1000)'],timeout=1)
        self.assertEqual((large.code,large.out,large.err),(1,'','limit'))
        self.enable_provenance(window=600)
        self.gate.pre_setter_provenance()
        self.assertFalse((self.root/'postboot-provenance.txt').exists())
        self.now=590
        self.gate.execute()
        self.assertFalse((self.root/'postboot-provenance.txt').exists())
        self.status('complete verified')

    def test_optional_sidecar_write_failure_does_not_change_gate(self):
        self.enable_provenance()
        (self.root/'postboot-provenance.txt').mkdir()
        self.gate.execute();self.assertEqual(self.writes(),MUTATIONS);self.status('complete verified')

    def test_provenance_strict_sidecar_report_and_raw_refusal(self):
        self.enable_provenance();self.gate.execute()
        path=self.root/'postboot-provenance.txt';raw=path.read_bytes();binding=report.read_status(self.gate.status,bind=True)[1]
        for bad in (raw[:-1]+b' path=PRIVATE\n',raw.replace(b'current_user=zero',b'current_user=123'),raw.replace(b'user_zero=running_unlocked',b'user_zero=PRIVATE'),
                    raw.replace(b'precheck=observed',b'precheck=identity_unverified'),raw.replace(b'recorded_convergence=two_reads',b'recorded_convergence=none'),
                    raw.replace(b'recorded_replay=not_eligible',b'recorded_replay=shell_pair_completed'),raw.replace(b'recorded_initial_pair=shell_pair_completed',b'recorded_initial_pair=attempt_failed'),
                    raw.replace(b'first_recorded_initial_observation=both_off',b'first_recorded_initial_observation=not_checked'),
                    raw.replace(b'record=terminal',b'record=partial'),raw.replace(binding.encode(),b'0'*64),
                    raw.replace(b'recorded_initial_pair=shell_pair_completed',b'recorded_initial_pair=attempt_started'),
                    raw+raw,b'X'*769):
            with self.assertRaises((ValueError,UnicodeError)):report.parse_provenance(bad,binding)
        argv=[sys.executable,str(Path(m.__file__).with_name('report-postboot-status.py')),str(self.gate.status),str(path)]
        out=subprocess.run(argv,capture_output=True,text=True)
        self.assertEqual(out.returncode,0);self.assertIn('Synthetic initial radio terminal provenance: precheck=observed',out.stdout)
        path.write_bytes(b'PRIVATE')
        out=subprocess.run(argv,capture_output=True,text=True)
        self.assertEqual(out.returncode,0);self.assertEqual(out.stdout,'- Synthetic postboot: complete / verified\n- Synthetic initial radio terminal provenance: unavailable\n')
        self.assertNotIn('PRIVATE',out.stdout+out.stderr)
        path.unlink();path.symlink_to(self.gate.status)
        with self.assertRaises(OSError):report.read_provenance(path,binding)


    def test_terminal_provenance_stale_receipt_same_status_content_and_replacement(self):
        self.enable_provenance();self.gate.execute()
        path=self.root/'postboot-provenance.txt';status=self.gate.status
        raw=path.read_bytes();status_raw=status.read_bytes();binding=report.read_status(status,bind=True)[1]
        self.assertIn(binding.encode(),raw)
        argv=[sys.executable,str(Path(m.__file__).with_name('report-postboot-status.py')),str(status),str(path)]
        result=subprocess.run(argv,capture_output=True,text=True)
        self.assertNotIn(binding,result.stdout+result.stderr)
        self.assertIn('precheck=observed',result.stdout)
        # Replace status with byte-identical new inode; old sidecar must refuse.
        old=status.stat();m.atomic(status,status_raw.decode())
        self.assertNotEqual(status.stat().st_ino,old.st_ino)
        self.assertEqual(status.read_bytes(),status_raw)
        self.assertNotEqual(report.read_status(status,bind=True)[1],binding)
        out=subprocess.run(argv,capture_output=True,text=True)
        self.assertEqual(out.returncode,0);self.assertIn('terminal provenance: unavailable',out.stdout)
        # Stale existing receipt stays untouched even after a new successful gate.
        self.gate.execute();self.assertEqual(path.read_bytes(),raw)
        with self.assertRaises(ValueError):self.provenance()
        # Same inode, same bytes, changed mtime -> refuse binding.
        path.unlink();self.gate.execute();old=status.stat();raw=path.read_bytes()
        os.utime(status,ns=(old.st_atime_ns,old.st_mtime_ns+100000000))
        self.assertEqual(status.stat().st_ino,old.st_ino)
        with self.assertRaises(ValueError):self.provenance()
        # Even reset mtime cannot restore ctime after intentional same-byte write.
        os.utime(status,ns=(old.st_atime_ns,old.st_mtime_ns))
        self.assertEqual(status.read_bytes(),status_raw)
        with self.assertRaises(ValueError):self.provenance()

    def test_terminal_provenance_snapshot_mismatch_and_receipt_io_fail_closed(self):
        from unittest import mock
        from types import SimpleNamespace
        self.enable_provenance()
        with mock.patch.object(m.os,'link',side_effect=OSError('PRIVATE_IO')):
            self.gate.execute()
        self.status('complete verified')
        self.assertFalse((self.root/'postboot-provenance.txt').exists())
        self.gate.execute()
        st=self.gate.status.stat()
        changed=SimpleNamespace(**{k:getattr(st,k) for k in
            ('st_mode','st_nlink','st_dev','st_ino','st_size','st_mtime_ns','st_ctime_ns')})
        changed.st_mtime_ns+=1
        with mock.patch.object(report.os,'fstat',side_effect=[st,changed]):
            details,binding=report.read_status(self.gate.status,bind=True)
        self.assertEqual(details[:2],('complete','verified'))
        self.assertIsNone(binding)
        with mock.patch.object(report.os,'fstat',return_value=st) as fstat:
            self.assertEqual(report.read(self.gate.status),('complete','verified'))
            self.assertEqual(fstat.call_count,1) # default legacy unchanged
        with mock.patch.object(report.os,'open',side_effect=AssertionError('no binding, no read')):
            with self.assertRaises(ValueError):report.read_provenance(self.root/'postboot-provenance.txt',None)
        path=self.root/'postboot-provenance.txt';old=path.read_bytes();path.unlink()
        with mock.patch.object(m.os,'fstat',side_effect=[st,changed]):
            self.gate.finalize_provenance()
        self.assertFalse(path.exists())
        # Receipt hardlink and symlink are independently refused.
        path.write_bytes(old);alias=self.root/'alias';os.link(path,alias)
        with self.assertRaises(ValueError):self.provenance()
        alias.unlink()
        self.assertEqual(self.provenance()['recorded_convergence'],'two_reads')

    def test_terminal_provenance_no_partial_timeout_or_preexisting_output(self):
        self.enable_provenance()
        self.gate.pre_setter_provenance();path=self.root/'postboot-provenance.txt'
        self.gate.record(recorded_initial_pair='attempt_started')
        self.assertFalse(path.exists())
        # Host interruption is not a genuine terminal mark; never publish a receipt.
        self.gate.execute_gate=lambda: (_ for _ in ()).throw(TimeoutError())
        with self.assertRaises(TimeoutError):self.gate.execute()
        self.assertFalse(path.exists())
        self.enable_provenance();self.gate.execute()
        old=path.read_bytes()
        # Pending status cannot accept even a well-formed former receipt.
        m.atomic(self.gate.status,'offline_verify pending\n')
        self.assertIsNone(report.read_status(self.gate.status,bind=True)[1])
        with self.assertRaises(ValueError):self.provenance()
        self.gate.execute();self.assertEqual(path.read_bytes(),old)
        with self.assertRaises(ValueError):self.provenance()
        # Symlink preexistence is not overwritten by optional publication.
        path.unlink();path.symlink_to(self.gate.status)
        self.gate.execute();self.assertTrue(path.is_symlink());self.status('complete verified')

    def test_actual_reviewed_postboot_stanza_with_effective_and_ineffective_reassert(self):
        # Exercise the actual helper CLI AND unchanged native runner postboot
        # through install stanza; fake adb records attempted install commands.
        # Initial successful disable replies have no effect; only the exact
        # reassert pair can change the fake state, and only in the positive mode.
        import ast
        sdk=self.root/'sdk';adb=sdk/'platform-tools'/'adb';adb.parent.mkdir(parents=True)
        trace=self.root/'radio-reassert-trace';qa=Path(m.__file__).resolve().parent;repo=qa.parent.parent
        # The integrated lane has no native runner file. Select its real
        # reviewed integrated runner instead; neither lane substitutes a
        # fake runner or weakens the actual install-gate stanza.
        native=qa/'run-native-public-qa.sh'
        path=native if native.exists() or native.is_symlink() else qa/'run-public-qa.sh'
        self.assertTrue(path.is_file() and not path.is_symlink())
        if (repo/'.git').exists():
            tracked=subprocess.run(['git','-C',str(repo),'ls-files','--error-unmatch','--',path.relative_to(repo).as_posix()],capture_output=True,text=True)
            self.assertEqual(tracked.returncode,0,tracked.stderr)
            self.assertEqual(tracked.stdout.splitlines(),[path.relative_to(repo).as_posix()])
        runner=path.read_text();lines=runner.splitlines(keepends=True)
        self.assertEqual(lines.count('exec 3>&1\n'),1);self.assertEqual(lines.count('finish(){\n'),1)
        checkpoints=runner.split('exec 3>&1\n',1)[1].split('finish(){\n',1)[0]
        prefix='QA_NATIVE_POSTBOOT_PROVENANCE_WINDOW=$((QA_WORK_DEADLINE-SECONDS)) ' if path==native else ''
        expected=['PHASE=emulator_postboot','qa_phase emulator_postboot',
                  prefix+'qa_bounded 600 python3 tools/qa/synthetic-avd-postboot.py "$ADB" "$WORK/webview.txt" "$WORK/postboot-status.txt" >>"$LOG" 2>&1',
                  'PHASE=install','qa_phase install','qa_substage install app_install',
                  'qa_bounded 120 "$ADB" -s emulator-5554 install "$APP" >>"$LOG" 2>&1',
                  'qa_substage install test_install',
                  'qa_bounded 120 "$ADB" -s emulator-5554 install "$TEST" >>"$LOG" 2>&1']
        for line in expected:self.assertEqual(lines.count(line+'\n'),1,line)
        start=lines.index(expected[0]+'\n');end=lines.index(expected[-1]+'\n')+1
        self.assertLess(start,end)
        stanza=''.join(lines[start:end])
        self.assertEqual([x for x in stanza.splitlines() if x.strip() and not x.startswith('#')],expected)
        adb.write_text(('#!'+sys.executable+'\nimport ast,os,sys\nfrom pathlib import Path\n'+
            'mapping='+repr(BASE)+'\nkey=tuple(sys.argv[3:]); assert sys.argv[1:3]==["-s","emulator-5554"]\n'+
            'trace=Path('+repr(str(trace))+')\nold=[ast.literal_eval(x) for x in trace.read_text().splitlines()] if trace.exists() else []\n'+
            'with trace.open("a") as f:f.write(repr(key)+"\\n")\n'+
            'if key[:1]==("install",):sys.exit(0)\n'+
            'assert key in mapping\n'+
            'if key in '+repr((self.WIFI_GET,self.WIFI_ON_GET,DATA_GET))+':\n'+
            '    done=os.environ["RADIO_EFFECTIVE"]=="1" and all(old.count(x)==2 for x in '+repr(MUTATIONS[1:])+')\n'+
            '    if not done:sys.stdout.write("Wifi is enabled\\n" if key=='+repr(self.WIFI_GET)+' else "1\\n");sys.exit(0)\n'+
            'sys.stdout.write(mapping[key])\n'))
        adb.chmod(0o700)
        for effective in ('0','1'):
            with self.subTest(effective=effective):
                work=self.root/('work-'+effective);work.mkdir();trace.unlink(missing_ok=True)
                env=dict(os.environ,ANDROID_HOME=str(sdk),RADIO_EFFECTIVE=effective,ADB=str(adb),WORK=str(work),LOG=str(work/'private-log'),APP='fake-app.apk',TEST='fake-test.apk')
                run=subprocess.run(['bash','-c','set -euo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\nexec 3>/dev/null\n'+checkpoints+'CHECKPOINT_PHASE=emulator_display_profile\n'+stanza+'printf "INSTALL_REACHED\\n"'],cwd=repo,env=env,capture_output=True,text=True,timeout=65)
                calls=[ast.literal_eval(x) for x in trace.read_text().splitlines()]
                self.assertEqual([x for x in calls if x in MUTATIONS+[AIRPLANE_SET]],MUTATIONS+MUTATIONS[1:])
                self.assertEqual(calls.count(self.WIFI_GET),4 if effective=='1' else m.OFFLINE_ATTEMPTS)
                self.assertEqual(run.returncode,0 if effective=='1' else 1,run.stderr)
                self.assertEqual(run.stdout,'INSTALL_REACHED\n' if effective=='1' else '')
                self.assertEqual([x for x in calls if x[:1]==('install',)],[('install','fake-app.apk'),('install','fake-test.apk')] if effective=='1' else [])
                self.assertEqual(report.read(work/'postboot-status.txt'),('complete','verified') if effective=='1' else ('offline_verify','verification_failed'))
                self.assertEqual((work/'webview.txt').exists(),effective=='1')
                if path==native:
                    proof=report.read_provenance(work/'postboot-provenance.txt',report.read_status(work/'postboot-status.txt',bind=True)[1])
                    self.assertEqual(proof['recorded_initial_pair'],'shell_pair_completed')
                    self.assertEqual(proof['recorded_replay'],'shell_pair_completed')
                    self.assertEqual(proof['first_recorded_initial_observation'],'both_on')
                    self.assertEqual(proof['last_recorded_initial_observation'],'both_off' if effective=='1' else 'both_on')
                    self.assertEqual(proof['recorded_convergence'],'two_reads' if effective=='1' else 'none')


    def test_wifi_readback_failure(self):
        self.responses[('shell','cmd','wifi','status')] = [m.Reply(0,'Wifi is enabled\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['wifi_status'],'enabled')
        self.assertEqual(d['seen_failures'],'wifi_status')
        self.assertEqual(self.calls.count(('shell','cmd','wifi','status')),m.OFFLINE_ATTEMPTS)
        self.assertNotIn(('shell','dumpsys','webviewupdate'),self.calls)

    def test_mobile_data_readback_failure(self):
        self.responses[DATA_GET] = [m.Reply(0,'1\n')]*(m.OFFLINE_ATTEMPTS-1)+[m.Reply(0,'null\n')]
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['mobile_setting'],'setting_missing')
        self.assertNotIn(AIRPLANE_SET,self.calls)

    def test_wifi_persisted_setting_failure(self):
        self.responses[('shell','settings','get','global','wifi_on')] = [m.Reply(0,'1\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['wifi_setting'],'setting_nonzero')

    def test_multisim_refusal(self):
        self.responses[('shell','getprop','persist.radio.multisim.config')] = [m.Reply(0,'dsds\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['sim_topology'],'multi_sim')

    def test_readback_ambiguous(self):
        self.responses[('shell','cmd','wifi','status')] = [m.Reply(0,'Wifi is enabled\nWifi is disabled\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['wifi_status'],'status_ambiguous')

    def test_initial_failures_then_two_stable_reads_pass(self):
        wifi=('shell','cmd','wifi','status')
        self.responses[wifi]=[m.Reply(0,'Wifi is enabled\n')]*8
        self.gate.execute();self.status('complete verified')
        self.assertEqual(self.calls.count(wifi),10)
        self.assertEqual([x for x in self.calls if x in MUTATIONS],MUTATIONS)

    def test_one_converged_final_read_never_passes(self):
        key=('shell','settings','get','global','mobile_data')
        self.responses[key]=[m.Reply(0,'null\n')]*9
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['mobile_setting'],'setting_missing')
        self.assertEqual(d['convergence'],'one_read')
        self.assertEqual(d['observation'],'previous_failure')
        self.assertEqual(d['seen_failures'],'mobile_setting')
        self.assertEqual(self.calls.count(key),10)
        self.assertEqual([x for x in self.calls if x in MUTATIONS],MUTATIONS)
        self.assertNotIn(('shell','dumpsys','webviewupdate'),self.calls)

    def test_probe_mask_preserves_different_failures_across_attempts(self):
        wifi=('shell','cmd','wifi','status')
        self.responses[wifi]=[m.Reply(0,'Wifi is enabled\n')]*9
        self.responses[('shell','settings','get','global','wifi_on')]=[m.Reply(0,'0\n')]*9+[m.Reply(0,'2\n')]
        self.responses[('shell','settings','get','global','mobile_data')]=[m.Reply(0,'null\n')]*10
        self.responses[('shell','getprop','persist.radio.multisim.config')]=[m.Reply(0,'unrecognized-private-string\n')]*10
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['wifi_status'],'verified')
        self.assertEqual(d['wifi_setting'],'setting_nonzero')
        self.assertEqual(d['mobile_setting'],'setting_missing')
        self.assertEqual(d['sim_topology'],'topology_unrecognized')
        self.assertEqual(d['seen_failures'],'wifi_status,wifi_setting,mobile_setting,sim_topology')
        self.assertNotIn('private',self.gate.status.read_text())

    def test_sim_guard_and_setting_predicates_not_weakened(self):
        for value in ('dsds','dsda','tsts'):
            self.assertEqual(m.Gate.sim_detail(m.Reply(0,value+'\n')),'multi_sim')
        for value in ('','ssss'):
            self.assertEqual(m.Gate.sim_detail(m.Reply(0,value+'\n')),'verified')
        for value in ('1','2','3','null','not-an-int','0\n0',' 0'):
            self.assertNotEqual(m.Gate.setting_detail(m.Reply(0,value+'\n')),'verified')
        self.assertEqual(m.Gate.setting_detail(m.Reply(0,'0\n')),'verified')
        self.assertEqual(m.Gate.wifi_status_detail(m.Reply(0,'Wifi is disabled\nWifi is connected to PRIVATE_SSID\n')),'connected')

    def test_named_probe_predicates_equivalent_to_original(self):
        import itertools
        statuses=[m.Reply(0,x) for x in ('Wifi is disabled\n','Wifi is enabled\n','Wifi is disabled\nWifi is connected to secret\n','Wifi is disabled\nWifi is disabled\n','garbage','')]+[m.Reply(124,''),m.Reply(1,'secret')]
        settings=[m.Reply(0,x) for x in ('0\n','1\n','2\n','3\n','null\n','0\n0\n',' 0\n','')]+[m.Reply(124,''),m.Reply(1,'secret')]
        sims=[m.Reply(0,x) for x in ('','ssss\n','dsds\n','dsda\n','tsts\n','unknown',' ssss ')]
        for wifi,wifi_on,data,sim in itertools.product(statuses,settings,settings,sims):
            lines=[line.strip() for line in wifi.out.splitlines()]
            states=[line for line in lines if line in ('Wifi is enabled','Wifi is disabled')]
            old=(m.Gate.clean(wifi) and states==['Wifi is disabled'] and not any(line.startswith('Wifi is connected to ') for line in lines) and m.Gate.clean(wifi_on) and wifi_on.out.splitlines()==['0'] and m.Gate.clean(data) and data.out.splitlines()==['0'] and m.Gate.clean(sim) and sim.out.strip() in ('','ssss'))
            new=all(x=='verified' for x in (m.Gate.wifi_status_detail(wifi),m.Gate.setting_detail(wifi_on),m.Gate.setting_detail(data),m.Gate.sim_detail(sim)))
            self.assertEqual(old,new)
    def test_multiple_readback_timeout_and_command_failure(self):
        self.responses[('shell','cmd','wifi','status')]=[m.Reply(124,'')]*m.OFFLINE_ATTEMPTS
        self.responses[('shell','settings','get','global','mobile_data')]=[m.Reply(1,'PRIVATE','SECRET')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','timeout')
        self.assertEqual(d['wifi_status'],'timeout')
        self.assertEqual(d['mobile_setting'],'command_failed')
        self.assertEqual(d['seen_failures'],'wifi_status,mobile_setting')
        self.assertNotIn('PRIVATE',self.gate.status.read_text())

    def test_identity_abort_stops_before_readback(self):
        self.responses[('shell','wm','density')]=[m.Reply(0,BASE[('shell','wm','density')])]*4+[m.Reply(124,'')]
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['identity'],'display_density_timeout')
        self.assertEqual(d['seen_failures'],'identity')
        self.assertEqual(d['observation'],'identity_abort')
        self.assertEqual(d['wifi_status'],'not_checked')
        self.assertNotIn(('shell','cmd','wifi','status'),self.calls)

    def nonzero(self, polls=30):
        self.responses[DATA_GET]=[m.Reply(0,'1\n')]*polls

    def test_radio_fallback_two_complete_samples_and_no_preference_write(self):
        self.nonzero();self.gate.execute()
        self.status('complete verified'+m.RADIO_PROOF)
        self.assertEqual(self.calls.count(DATA_GET),12)
        self.assertEqual(self.calls.count(AIRPLANE_SET),1)
        for key in (AIRPLANE_GET,TELEPHONY_GET,NETWORK_GET):self.assertEqual(self.calls.count(key),2)
        self.assertEqual([x for x in self.calls if x in MUTATIONS+[AIRPLANE_SET]],MUTATIONS+[AIRPLANE_SET])
        self.assertNotIn('PRIVATE',self.gate.status.read_text())
        self.assertEqual(report.read_details(self.gate.status)[2]['mobile_setting'],'setting_nonzero')

    def test_actual_cli_airplane_mode_with_fake_adb(self):
        sdk=self.root/'sdk';adb=sdk/'platform-tools'/'adb';adb.parent.mkdir(parents=True)
        mapping=dict(BASE);mapping[DATA_GET]='1\n';mapping[TELEPHONY_GET]=TELEPHONY_UNKNOWN
        trace=self.root/'trace';adb.write_text(('#!'+sys.executable+'\nimport sys\nfrom pathlib import Path\n'+
            'mapping='+repr(mapping)+'\nkey=tuple(sys.argv[3:])\n'+
            'assert sys.argv[1:3]==["-s","emulator-5554"] and key in mapping\n'+
            'with Path('+repr(str(trace))+').open("a") as f:f.write(repr(key)+"\\n")\n'+
            'sys.stdout.write(mapping[key])\n'))
        adb.chmod(0o700)
        run=subprocess.run([sys.executable,str(Path(m.__file__)),str(adb),str(self.gate.webview),str(self.gate.status)],env=dict(os.environ,ANDROID_HOME=str(sdk)),capture_output=True,text=True,timeout=45)
        self.assertEqual((run.returncode,run.stdout,run.stderr),(0,'',''))
        self.status('complete verified'+m.RADIO_UNKNOWN_PROOF)
        out=subprocess.run([sys.executable,str(Path(report.__file__)),str(self.gate.status)],capture_output=True,text=True)
        self.assertEqual(out.returncode,0);self.assertIn('mode=airplane_radio_isolated',out.stdout);self.assertIn('legacy=initial_unknown_with_empty_precise_inventory',out.stdout);self.assertNotIn('PRIVATE',out.stdout+out.stderr)
        lines=trace.read_text().splitlines();self.assertEqual(lines.count(repr(AIRPLANE_SET)),1)
        for probe in (TELEPHONY_GET,NETWORK_GET,AIRPLANE_GET):self.assertEqual(lines.count(repr(probe)),2)

    def test_only_all_ten_single_failure_samples_can_trigger(self):
        self.nonzero()
        wifi=('shell','cmd','wifi','status')
        self.responses[wifi]=[m.Reply(0,'Wifi is enabled\n')]
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['seen_failures'],'wifi_status,mobile_setting')
        self.assertNotIn(AIRPLANE_SET,self.calls)

    def test_radio_fallback_setter_failure_never_repeated(self):
        self.nonzero();self.responses[AIRPLANE_SET]=[m.Reply(124,'')]
        self.refusal('airplane_enable','timeout')
        self.assertEqual(self.calls.count(AIRPLANE_SET),1)
        self.assertNotIn(AIRPLANE_GET,self.calls)

    def test_radio_fallback_active_legacy_refuses(self):
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,TELEPHONY.replace('mDataConnectionState=0','mDataConnectionState=2'))]*10
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual(d['telephony'],'data_not_disconnected')
        self.assertEqual((d['legacy_state'],d['precise_inventory']),('connected','empty'))
        self.assertEqual(d['mobile_setting'],'setting_nonzero')
        self.assertEqual(self.calls.count(TELEPHONY_GET),10)
        self.assertNotIn(('shell','dumpsys','webviewupdate'),self.calls)

    def test_unknown_legacy_accepts_only_with_full_two_read_proof(self):
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,TELEPHONY_UNKNOWN)]*2
        self.gate.execute();self.status('complete verified'+m.RADIO_UNKNOWN_PROOF)
        self.assertEqual(self.calls.count(TELEPHONY_GET),2)
        proof=report.read_details(self.gate.status)[2]
        self.assertEqual(proof['legacy'],'initial_unknown_with_empty_precise_inventory')
        self.assertEqual(proof['precise_inventory'],'empty')
        self.assertNotEqual(proof['telephony'],'powered_off_disconnected')
        self.assertEqual(self.calls.count(AIRPLANE_SET),1)

    def test_mixed_legacy_samples_reset_streak(self):
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,TELEPHONY_UNKNOWN),m.Reply(0,TELEPHONY),m.Reply(0,TELEPHONY)]
        self.gate.execute();self.status('complete verified'+m.RADIO_PROOF)
        self.assertEqual(self.calls.count(TELEPHONY_GET),3)

    def test_alternating_legacy_never_reports_stable(self):
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,x) for x in (TELEPHONY_UNKNOWN,TELEPHONY)*5]
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual((d['observation'],d['convergence']),('legacy_unstable','one_read'))
        self.assertEqual((d['legacy_state'],d['precise_inventory']),('disconnected','empty'))
        self.assertEqual(self.calls.count(TELEPHONY_GET),10)
        self.assertNotIn(('shell','dumpsys','webviewupdate'),self.calls)

    def test_precise_nonempty_refuses_for_both_legacy_modes(self):
        for original,legacy in ((TELEPHONY,'disconnected'),(TELEPHONY_UNKNOWN,'unknown')):
            with self.subTest(legacy=legacy):
                raw=original.replace('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={PRIVATE_APN=PRIVATE_STATE}')
                self.assertEqual(m.Gate.telephony_detail(m.Reply(0,raw)),('precise_not_empty',legacy,'nonempty'))
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,TELEPHONY_UNKNOWN.replace('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={PRIVATE_APN=PRIVATE_STATE}'))]*10
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual((d['telephony'],d['legacy_state'],d['precise_inventory']),('precise_not_empty','unknown','nonempty'))
        self.assertNotIn('PRIVATE',self.gate.status.read_text())

    def test_unknown_legacy_never_passes_active_framework_or_radio(self):
        self.nonzero();self.responses[TELEPHONY_GET]=[m.Reply(0,TELEPHONY_UNKNOWN)]*10
        self.responses[NETWORK_GET]=[m.Reply(0,NETWORK.replace('Current Networks:\n','Current Networks:\n  PRIVATE_ETHERNET\n'))]*10
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual((d['telephony'],d['legacy_state'],d['precise_inventory'],d['network']),('verified','unknown','empty','agents_present'))
        self.assertEqual(m.Gate.telephony_detail(m.Reply(0,TELEPHONY_UNKNOWN.replace('mRadioPowerState=0','mRadioPowerState=2'))),('radio_not_off','not_checked','not_checked'))

    def test_radio_fallback_no_single_converged_read_pass(self):
        self.nonzero();self.responses[AIRPLANE_GET]=[m.Reply(0,'disabled\n')]*9
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual((d['airplane'],d['convergence'],d['observation']),('disabled','one_read','previous_failure'))

    def test_radio_fallback_reverify_after_missing_webview_without_setter(self):
        self.nonzero();self.responses[('parser',)]=[m.Reply(1,'ACTIVE_MISSING\n')]
        self.gate.execute();self.status('complete verified'+m.RADIO_PROOF)
        self.assertEqual(self.calls.count(AIRPLANE_SET),1)
        self.assertEqual(self.calls.count(TELEPHONY_GET),4)

    def test_radio_fallback_reverify_failure_not_previous_success(self):
        self.nonzero();self.responses[('parser',)]=[m.Reply(1,'ACTIVE_MISSING\n')]
        self.responses[NETWORK_GET]=[m.Reply(0,NETWORK)]*2+[m.Reply(0,NETWORK.replace('Current Networks:\n','Current Networks:\n  PRIVATE_AGENT\n'))]*10
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual(d['network'],'agents_present')
        self.assertNotIn('airplane_radio_isolated',self.gate.status.read_text())
        self.assertEqual(self.calls.count(AIRPLANE_SET),1)

    def test_radio_fallback_preference_changes_refusal(self):
        self.nonzero(m.OFFLINE_ATTEMPTS)
        d=self.refusal('airplane_verify','verification_failed')
        self.assertEqual(d['mobile_setting'],'verified')
        self.assertNotIn('airplane_radio_isolated',self.gate.status.read_text())

    def test_telephony_exact_source_shape_negatives(self):
        self.assertEqual(m.Gate.telephony_detail(m.Reply(0,TELEPHONY)),('verified','disconnected','empty'))
        self.assertEqual(m.Gate.telephony_detail(m.Reply(0,TELEPHONY_UNKNOWN)),('verified','unknown','empty'))
        cases=[(TELEPHONY.replace('Phone Id=0','Phone Id=1'),'modem_unknown'),
               (TELEPHONY.replace('Phone Id=0','Phone Id=0\n  Phone Id=1'),'multi_modem'),
               (TELEPHONY.replace('mRadioPowerState=0','mRadioPowerState=2'),'radio_not_off'),
               (TELEPHONY.replace('mVoiceRegState=3(POWER_OFF)','mVoiceRegState=1(OUT_OF_SERVICE)'),'service_not_off'),
               (TELEPHONY.replace('mDataRegState=3(POWER_OFF)','mDataRegState=0(IN_SERVICE)'),'service_not_off'),
               (TELEPHONY.replace('mDataConnectionState=0','mDataConnectionState=2'),'data_not_disconnected'),
               (TELEPHONY.replace('registrations: count=1','registrations: count=2'),'dump_invalid'),
               (TELEPHONY.split('registrations:')[0],'dump_invalid'),
               (TELEPHONY.replace('mRadioPowerState=0','mRadioPowerState=0\n  mRadioPowerState=0'),'dump_invalid'),
               (TELEPHONY.replace('other=PRIVATE_SERVICE','mVoiceRegState=0(IN_SERVICE)'),'service_not_off'),
               (TELEPHONY+'*** SERVICE telephony.registry DUMP TIMEOUT ***\n','dump_invalid'),
               (TELEPHONY.replace('mRadioPowerState=0','mRadioPowerState=0\n'),'dump_invalid'),
               (TELEPHONY[:-1],'dump_invalid'),
               ('x'*(m.RADIO_DUMP_MAX+1)+'\n','dump_invalid')]
        for raw,expected in cases:
            with self.subTest(expected=expected):self.assertEqual(m.Gate.telephony_detail(m.Reply(0,raw))[0],expected)
        self.assertEqual(m.Gate.telephony_detail(m.Reply(124,'')),('timeout','not_checked','not_checked'))
        self.assertEqual(m.Gate.telephony_detail(m.Reply(1,'PRIVATE','PRIVATE')),('command_failed','not_checked','not_checked'))

    def test_precise_exact_boundaries_and_all_legacy_enum_values(self):
        for code,legacy in [('1','connecting'),('2','connected'),('3','suspended'),('4','disconnecting'),('5','handover'),('6','unrecognized'),('-2','unrecognized'),(' 0','unrecognized'),('00','unrecognized'),('SECRET','unrecognized')]:
            raw=TELEPHONY.replace('mDataConnectionState=0','mDataConnectionState='+code)
            self.assertEqual(m.Gate.telephony_detail(m.Reply(0,raw)),('data_not_disconnected',legacy,'empty'))
        mutations=[('    mPreciseDataConnectionStates={}\n','', 'missing'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={}\n    mPreciseDataConnectionStates={}', 'ambiguous'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates=null','malformed'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={','malformed'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={ }','nonempty'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={} ','malformed'),
                   ('    mPreciseDataConnectionStates={}','      mPreciseDataConnectionStates={}', 'malformed'),
                   ('    mCallNetworkType=0\n','', 'malformed'),
                   ('    mOutgoingCallEmergencyNumber=null\n','', 'malformed'),
                   ('    mCallNetworkType=0\n','    mCallNetworkType=0\n    PRIVATE_OTHER\n', 'malformed'),
                   ('mPreciseDataConnectionStates={}','mPreciseDataConnectionStates={}\n    PRIVATE_OTHER', 'malformed')]
        for original,legacy in ((TELEPHONY,'disconnected'),(TELEPHONY_UNKNOWN,'unknown')):
            for old,new,precise in mutations:
                with self.subTest(legacy=legacy,precise=precise):
                    self.assertEqual(m.Gate.telephony_detail(m.Reply(0,original.replace(old,new))),('precise_not_empty',legacy,precise))

    def test_network_complete_empty_source_shape_negatives(self):
        self.assertEqual(m.Gate.network_detail(m.Reply(0,NETWORK)),'verified')
        cases=[(NETWORK.replace('Active default network: none','Active default network: 123'),'default_present'),
               (NETWORK.replace('Current Networks:\n','Current Networks:\n  PRIVATE_ETHERNET\n'),'agents_present'),
               (NETWORK.replace('Current Networks:\n','Current Networks:\n  PRIVATE_VPN\n'),'agents_present'),
               (NETWORK.replace('Current Networks:\n','Current Networks:\nCurrent Networks:\n'),'dump_invalid'),
               (NETWORK.replace('Active default network: none','Active default network:none\nActive default network: none'),'dump_invalid'),
               (NETWORK.replace('Current Networks:\n',''),'dump_invalid'),
               (NETWORK.replace('Status for known UIDs:\n',''),'dump_invalid'),
               (NETWORK.replace('Active default network: none','Active default network: UNKNOWN'),'dump_invalid'),
               (NETWORK.split('Background firewall')[0],'dump_invalid'),
               (NETWORK+'*** SERVICE connectivity DUMP TIMEOUT ***\n','dump_invalid'),
               (NETWORK.replace('Current Networks:\n\n','Current Networks:\n'),'dump_invalid'),
               (NETWORK.replace('Network Requests:','  Network Requests:'),'dump_invalid'),
               (NETWORK[:-1],'dump_invalid'),
               ('Permission Denial: SECRET\n','dump_invalid')]
        for raw,expected in cases:
            with self.subTest(expected=expected):self.assertEqual(m.Gate.network_detail(m.Reply(0,raw)),expected)
        self.assertEqual(m.Gate.network_detail(m.Reply(124,'')),'timeout')
        self.assertEqual(m.Gate.network_detail(m.Reply(1,'PRIVATE','PRIVATE')),'command_failed')

    def test_airplane_status_exact(self):
        for value,expected in [('enabled\n','verified'),('disabled\n','disabled'),('enabled\ndisabled\n','status_invalid'),(' enabled\n','status_invalid'),('','status_invalid')]:
            self.assertEqual(m.Gate.airplane_detail(m.Reply(0,value)),expected)

    def test_webview_dump_timeout(self):
        self.responses[('shell','dumpsys','webviewupdate')] = [m.Reply(0,'*** SERVICE webviewupdate DUMP TIMEOUT ***\n')]
        self.refusal('webview_dump','verification_failed')

    def test_webview_classifier(self):
        self.classifier = m.Reply(1,'VERSION_BELOW_MINIMUM\n')
        self.refusal('webview_verify','VERSION_BELOW_MINIMUM')
        self.assertEqual(self.calls.count(('parser',)),1)

    def test_missing_active_provider_then_ready_reverified(self):
        self.responses[('shell','dumpsys','webviewupdate')] = [m.Reply(0,'Current WebView package is null\n')]
        self.responses[('parser',)] = [m.Reply(1,'ACTIVE_MISSING\n')]
        self.gate.execute();self.status('complete verified')
        self.assertEqual(self.calls.count(('parser',)),2)
        self.assertEqual(self.calls.count(('shell','dumpsys','webviewupdate')),2)
        self.assertEqual(self.calls.count(('shell','settings','get','global','wifi_on')),4)
        self.assertEqual([x for x in self.calls if x in MUTATIONS],MUTATIONS)

    def test_missing_active_provider_exhausts_bounded_retries(self):
        self.classifier=m.Reply(1,'ACTIVE_MISSING\n')
        self.refusal('webview_verify','ACTIVE_MISSING')
        self.assertEqual(self.calls.count(('parser',)),3)

    def test_webview_classifier_timeout(self):
        self.classifier = m.Reply(124,'')
        self.refusal('webview_verify','timeout')

    def test_untrusted_classifier_output(self):
        self.classifier = m.Reply(1,'INVALID private data\n')
        self.refusal('webview_verify','verification_failed')


if __name__ == '__main__':
    unittest.main()

#!/usr/bin/env python3
"""Mocked host-only tests; no adb, emulator or network."""
import importlib.util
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
    ('shell','input','keyevent','82'): '',
    ('shell','svc','wifi','disable'): '',
    ('shell','svc','data','disable'): '',
    ('shell','cmd','wifi','status'): 'Wifi is disabled\nWifi is not connected\n',
    ('shell','settings','get','global','mobile_data'): '0\n',
    ('shell','settings','get','global','wifi_on'): '0\n',
    ('shell','getprop','persist.radio.multisim.config'): '\n',
    ('shell','dumpsys','webviewupdate'): 'Current WebView package (name, version): (com.google.android.webview, 125.0.1.1)\n',
}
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
        if stage == 'offline_verify':
            self.assertIsNotNone(details)
            return details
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

    def test_wifi_readback_failure(self):
        self.responses[('shell','cmd','wifi','status')] = [m.Reply(0,'Wifi is enabled\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['wifi_status'],'enabled')
        self.assertEqual(d['seen_failures'],'wifi_status')
        self.assertEqual(self.calls.count(('shell','cmd','wifi','status')),m.OFFLINE_ATTEMPTS)
        self.assertNotIn(('shell','dumpsys','webviewupdate'),self.calls)

    def test_mobile_data_readback_failure(self):
        self.responses[('shell','settings','get','global','mobile_data')] = [m.Reply(0,'1\n')]*m.OFFLINE_ATTEMPTS
        d=self.refusal('offline_verify','verification_failed')
        self.assertEqual(d['mobile_setting'],'setting_nonzero')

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

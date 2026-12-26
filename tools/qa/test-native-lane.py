#!/usr/bin/env python3
"""Private host/mock checks only. This never launches ADB, CI or an emulator."""
import copy,hashlib,importlib.util,json,os,pathlib,shutil,subprocess,sys,tempfile,unittest,zipfile,warnings,xml.etree.ElementTree as ET
from pathlib import Path
HERE=Path(__file__).parent

def mod(name):
    p=HERE/(name+'.py');s=importlib.util.spec_from_file_location(name,p);x=importlib.util.module_from_spec(s);s.loader.exec_module(x);return x
lane=mod('verify-native-lane-source');assets=mod('verify-native-runner-assets');jvm=mod('verify-native-jvm-results')
# Test uses actual locally regenerated six pinned assets, never downloads or device results.
if len(sys.argv)!=3:raise SystemExit('usage: test-native-lane.py VERIFIED_GENERATED_ASSET_DIR NF_SOURCE_TOOLS_DIR')
GENERATED=Path(sys.argv.pop(1)).absolute(); NF=Path(sys.argv.pop(1)).absolute(); m=json.loads((HERE/'native-lane-source-preimages.json').read_text())

def lock():
    d=dict(m['baseline_source_sha256']);d.update({k:v['after'] for k,v in m['native_overlay'].items()});d.update({k:v['after'] for k,v in m['reviewed_recovery_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_epub_save_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_radio_delta'].items()});d.update(m['lane_additions']);d.update({k:v['after'] for k,v in m['reviewed_xlsx_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_ready_diagnostic_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_ready_breadcrumb_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_phase_timeout_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_surface_observation_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_short_height_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_zero_height_layout_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_document_root_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_supplemental_product_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_supplemental_qa_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_supplemental_runner_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_supplemental_workflow_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_supplemental_seal_control_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_structural_product_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_structural_qa_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_structural_runner_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_structural_workflow_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_xlsx_structural_seal_control_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_native_regression_product_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_native_regression_qa_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_notebook_canvas_resource_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_native166_runner_delta'].items()});d.update({k:v['after'] for k,v in m['reviewed_native166_seal_control_delta'].items()})
    for revision in ('reviewed_notebook_adaptive_product_delta','reviewed_epub_image_reveal_qa_delta','reviewed_native172_runner_delta','reviewed_native172_seal_control_delta','reviewed_epub_image_action_qa_delta','reviewed_radio_provenance_delta','reviewed_native172_action_provenance_seal_control_delta','reviewed_epub_replace_label_product_delta','reviewed_epub_replace_field_qa_delta','reviewed_native172_format_field_seal_control_delta','reviewed_epub_image_picker_input_qa_delta','reviewed_native172_format_picker_seal_control_delta'):
        d.update({k:v['after'] for k,v in m[revision].items()})
    d[m['self_path']]=hashlib.sha256((HERE/'native-lane-source-preimages.json').read_bytes()).hexdigest()
    outputs=copy.deepcopy(m['baseline_outputs']);outputs['web'].update({k:v['after'] for k,v in m['reviewed_xlsx_short_height_output_delta'].items()});outputs['web'].update({k:v['after'] for k,v in m['reviewed_xlsx_document_root_output_delta'].items()})
    return {'source_sha256':d,'tools':copy.deepcopy(m['baseline_tools']),'outputs':outputs}
class Source(unittest.TestCase):
    def test_exact(self):self.assertTrue(lane.validate(lock(),m))
    def test_changed_production(self):
        x=lock();key=next(k for k in x['source_sha256'] if k.startswith('app/'));x['source_sha256'][key]='0'*64
        with self.assertRaises(ValueError):lane.validate(x,m)
    def test_changed_old_workflow(self):
        x=lock();x['source_sha256']['tools/qa/run-public-qa.sh']='0'*64
        with self.assertRaises(ValueError):lane.validate(x,m)
    def test_missing_extra_delta(self):
        for add in (False,True):
            x=lock();k=next(iter(m['lane_additions']))
            if add:x['source_sha256']['extra.txt']='0'*64
            else:del x['source_sha256'][k]
            with self.assertRaises(ValueError):lane.validate(x,m)
    def test_changed_tools_outputs(self):
        for key in ('tools','outputs'):
            x=lock();x[key]={}
            with self.assertRaises(ValueError):lane.validate(x,m)
    def test_previous_hash(self):
        bad=copy.deepcopy(m);k=next(iter(bad['native_overlay']));bad['native_overlay'][k]['before']='0'*64
        with self.assertRaises(ValueError):lane.validate(lock(),bad)
    def test_recovery_exact_preimages_and_postimages(self):
        for key in m['reviewed_recovery_delta']:
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad['reviewed_recovery_delta'][key][side]='0'*64
                if side=='before':bad['baseline_source_sha256'][key]='0'*64
                else:x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad['reviewed_recovery_delta'][key];x['source_sha256'][key]=m['baseline_source_sha256'][key]
            with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_radio_exact_preimages_postimages_and_closed_scope(self):
        for key in m['reviewed_radio_delta']:
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad['reviewed_radio_delta'][key][side]='0'*64
                if side=='before':bad['baseline_source_sha256'][key]='0'*64
                else:x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad['reviewed_radio_delta'][key];x['source_sha256'][key]=m['baseline_source_sha256'][key]
            with self.assertRaises(ValueError):lane.validate(x,bad)
        # No new arbitrary baseline helper or production path may ride on
        # the two exact reviewed synthetic-radio exceptions.
        for key in ('tools/qa/verify-webview.py','tools/qa/run-public-qa.sh','tools/qa/qa-work-deadline.sh',next(iter(m['reviewed_recovery_delta']))):
            bad=copy.deepcopy(m);x=lock();bad['reviewed_radio_delta'][key]={'before':m['baseline_source_sha256'][key],'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();del bad['reviewed_radio_delta']
        with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_epub_save_exact_preimages_postimages_and_closed_scope(self):
        for key in m['reviewed_epub_save_delta']:
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad['reviewed_epub_save_delta'][key][side]='0'*64
                if side=='before':bad['baseline_source_sha256'][key]='0'*64
                else:x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad['reviewed_epub_save_delta'][key];x['source_sha256'][key]=m['baseline_source_sha256'][key]
            with self.assertRaises(ValueError):lane.validate(x,bad)
        unrelated=next(k for k in m['baseline_source_sha256'] if k.startswith('app/') and k not in m['reviewed_recovery_delta'] and k not in m['reviewed_epub_save_delta'])
        for key in (unrelated,next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_radio_delta'])),'tools/qa/run-public-qa.sh'):
            bad=copy.deepcopy(m);x=lock();bad['reviewed_epub_save_delta'][key]={'before':m['baseline_source_sha256'][key],'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();del bad['reviewed_epub_save_delta']
        with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_coordinated_unreviewed_production_mutation(self):
        key=next(k for k in m['baseline_source_sha256'] if k.startswith('app/') and k not in m['reviewed_recovery_delta'] and k not in m['reviewed_epub_save_delta'])
        bad=copy.deepcopy(m);x=lock();bad['baseline_source_sha256'][key]='0'*64;x['source_sha256'][key]='0'*64
        with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();bad['reviewed_recovery_delta'][key]={'before':m['baseline_source_sha256'][key],'after':'0'*64};x['source_sha256'][key]='0'*64
        with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in ('tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/verify-jvm-results.py','tools/qa/run-public-qa.sh'):
            bad=copy.deepcopy(m);x=lock();bad['baseline_source_sha256'][key]='0'*64;x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_coordinated_lane_and_qa_mutations(self):
        for key in m['lane_additions']:
            if key=='tools/qa/verify-native-lane-source.py':continue # self pinned by externally reviewed manifest/lock
            bad=copy.deepcopy(m);x=lock();bad['lane_additions'][key]='0'*64;x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in m['native_overlay']:
            bad=copy.deepcopy(m);x=lock();bad['native_overlay'][key]['after']='0'*64;x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_xlsx_exact_approved_paths_only(self):
        for key,entry in m['reviewed_xlsx_delta'].items():
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad['reviewed_xlsx_delta'][key][side]='0'*64
                if side=='after':x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad['reviewed_xlsx_delta'][key]
            if entry['before'] is None:del x['source_sha256'][key]
            else:x['source_sha256'][key]=entry['before']
            with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in ('extra.txt','tools/qa/run-public-qa.sh',next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_radio_delta']))):
            bad=copy.deepcopy(m);x=lock();bad['reviewed_xlsx_delta'][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_xlsx_ready_diagnostic_exact_revision_only(self):
        revision='reviewed_xlsx_ready_diagnostic_delta'
        self.assertEqual(len(m[revision]),4)
        for key,entry in m[revision].items():
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                if side=='after':x['source_sha256'][key]='0'*64
                else:
                    if key in bad['reviewed_xlsx_delta']:bad['reviewed_xlsx_delta'][key]['after']='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad[revision][key]
            if entry['before'] is None:del x['source_sha256'][key]
            else:x['source_sha256'][key]=entry['before']
            with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in ('extra.txt','tools/qa/run-native-public-qa.sh','.github/workflows/native-synthetic-qa.yml','tools/qa/run-public-qa.sh','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json',next(iter(m['reviewed_xlsx_delta'])),next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_radio_delta']))):
            bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();del bad[revision]
        with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_xlsx_ready_breadcrumb_exact_revision_only(self):
        revision='reviewed_xlsx_ready_breadcrumb_delta'
        self.assertEqual(len(m[revision]),3)
        for key,entry in m[revision].items():
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                if side=='after':x['source_sha256'][key]='0'*64
                elif key in bad['lane_additions']:bad['lane_additions'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad[revision][key]
            if entry['before'] is None:del x['source_sha256'][key]
            else:x['source_sha256'][key]=entry['before']
            with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in ('extra.txt','.github/workflows/native-synthetic-qa.yml','tools/qa/run-public-qa.sh','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json',next(iter(m['reviewed_xlsx_delta'])),next(iter(m['reviewed_xlsx_ready_diagnostic_delta'])),next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_radio_delta']))):
            bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();del bad[revision]
        with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_xlsx_phase_timeout_exact_revision_only(self):
        revision='reviewed_xlsx_phase_timeout_delta'
        self.assertEqual(len(m[revision]),11)
        for key,entry in m[revision].items():
            for side in ('before','after'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                if side=='after':x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad[revision][key];x['source_sha256'][key]=entry['before']
            with self.assertRaises(ValueError):lane.validate(x,bad)
        for key in ('extra.txt','.github/workflows/native-synthetic-qa.yml','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml',next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_epub_save_delta'])),next(iter(m['reviewed_radio_delta']))):
            bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();del bad[revision]
        with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_xlsx_surface_and_short_height_exact_new_layers_only(self):
        for revision,count in (('reviewed_xlsx_surface_observation_delta',11),('reviewed_xlsx_short_height_delta',5),('reviewed_xlsx_zero_height_layout_delta',14),('reviewed_xlsx_document_root_delta',6)):
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
            for key in ('extra.txt','.github/workflows/native-synthetic-qa.yml','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml',next(iter(m['reviewed_recovery_delta'])),next(iter(m['reviewed_epub_save_delta'])),next(iter(m['reviewed_radio_delta']))):
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);x=lock();del bad[revision]
            with self.assertRaises(ValueError):lane.validate(x,bad)
    def test_supplemental_exact_layers_and_receipt_only(self):
        revisions=(('reviewed_supplemental_product_delta',20),('reviewed_supplemental_qa_delta',24),('reviewed_supplemental_runner_delta',11),('reviewed_supplemental_workflow_delta',1),('reviewed_supplemental_seal_control_delta',1))
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
            for key in ('extra.txt','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml','tools/qa/preflight.py','.github/workflows/public-synthetic-qa.yml'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        receipt='tools/qa/observed/EPUBCHECK-QA-RECEIPT.json'
        self.assertIn(receipt,m['reviewed_supplemental_runner_delta'])
        x=lock();x['source_sha256'][receipt]='0'*64
        with self.assertRaises(ValueError):lane.validate(x,m)
        x=lock();x['tools']['epubcheck']={'sha256':'0'*64}
        with self.assertRaises(ValueError):lane.validate(x,m)
    def test_xlsx_structural_exact_layers_and_closed_scope(self):
        revisions=(('reviewed_xlsx_structural_product_delta',5),('reviewed_xlsx_structural_qa_delta',8),('reviewed_xlsx_structural_runner_delta',8),('reviewed_xlsx_structural_workflow_delta',1),('reviewed_xlsx_structural_seal_control_delta',1))
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
            for key in ('extra.txt','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml','tools/qa/preflight.py','.github/workflows/public-synthetic-qa.yml','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        self.assertEqual(m['reviewed_xlsx_structural_workflow_delta']['.github/workflows/native-synthetic-qa.yml']['before'],m['reviewed_supplemental_workflow_delta']['.github/workflows/native-synthetic-qa.yml']['after'])
        self.assertEqual(m['reviewed_xlsx_structural_seal_control_delta']['tools/qa/test-native-lane.py']['before'],m['reviewed_xlsx_structural_runner_delta']['tools/qa/test-native-lane.py']['after'])
    def test_native166_exact_layers_and_closed_scope(self):
        revisions=(('reviewed_native_regression_product_delta', 7), ('reviewed_native_regression_qa_delta', 3), ('reviewed_notebook_canvas_resource_delta', 2), ('reviewed_native166_runner_delta', 8), ('reviewed_native166_seal_control_delta', 1))
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
            for key in ('extra.txt','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml','tools/qa/preflight.py','.github/workflows/public-synthetic-qa.yml','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        self.assertEqual(m['reviewed_native166_runner_delta']['tools/qa/test-native-lane.py']['before'],m['reviewed_xlsx_structural_seal_control_delta']['tools/qa/test-native-lane.py']['after'])
        self.assertEqual(m['reviewed_native166_seal_control_delta']['tools/qa/test-native-lane.py']['before'],m['reviewed_native166_runner_delta']['tools/qa/test-native-lane.py']['after'])
    def test_native172_exact_product_qa_runner_and_control_layers(self):
        revisions=(('reviewed_notebook_adaptive_product_delta',3),('reviewed_epub_image_reveal_qa_delta',3),('reviewed_native172_runner_delta',7),('reviewed_native172_seal_control_delta',1))
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
                x=lock()
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,m)
            for key in ('extra.txt','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml','tools/qa/preflight.py',
                        '.github/workflows/native-synthetic-qa.yml','tools/web-assets/candidate/README.md',
                        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java',
                        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTest.java',
                        'tools/qa/verify-notebook-canvas-resource.py','tools/qa/synthetic-avd-postboot.py'):
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        self.assertEqual(m['reviewed_native172_runner_delta']['tools/qa/test-native-lane.py']['before'],m['reviewed_native166_seal_control_delta']['tools/qa/test-native-lane.py']['after'])
        self.assertEqual(m['reviewed_native172_seal_control_delta']['tools/qa/test-native-lane.py']['before'],m['reviewed_native172_runner_delta']['tools/qa/test-native-lane.py']['after'])
        self.assertFalse(set(m['reviewed_notebook_adaptive_product_delta'])&set(m['reviewed_epub_image_reveal_qa_delta']))
    def test_native172_action_provenance_exact_layers(self):
        revisions=(('reviewed_epub_image_action_qa_delta',3),('reviewed_radio_provenance_delta',4),('reviewed_native172_action_provenance_seal_control_delta',1))
        forbidden=('extra.txt','tools/qa/run-public-qa.sh','app/src/main/AndroidManifest.xml','tools/qa/preflight.py',
                   '.github/workflows/native-synthetic-qa.yml','tools/web-assets/candidate/README.md',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTest.java',
                   'tools/qa/verify-notebook-canvas-resource.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json')
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
                x=lock()
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,m)
            for key in forbidden:
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        image='qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java'
        runner='tools/qa/run-native-public-qa.sh'
        report='tools/qa/test-native-lane.py'
        self.assertEqual(m['reviewed_epub_image_action_qa_delta'][image]['before'],m['reviewed_epub_image_reveal_qa_delta'][image]['after'])
        self.assertEqual(m['reviewed_radio_provenance_delta'][runner]['before'],m['reviewed_native172_runner_delta'][runner]['after'])
        self.assertEqual(m['reviewed_native172_action_provenance_seal_control_delta'][report]['before'],m['reviewed_native172_seal_control_delta'][report]['after'])
        self.assertFalse(set(m['reviewed_epub_image_action_qa_delta'])&set(m['reviewed_radio_provenance_delta']))
        self.assertEqual(lock()['source_sha256']['tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json'],'11f9c9d709cd039f0fd25e41552d69ae692368430655f9f6cce57eab8c50e8f0')
    def test_native172_format_fields_exact_layers(self):
        revisions=(('reviewed_epub_replace_label_product_delta',1),('reviewed_epub_replace_field_qa_delta',3),('reviewed_native172_format_field_seal_control_delta',1))
        forbidden=('extra.txt','tools/qa/run-public-qa.sh','tools/qa/run-native-public-qa.sh','tools/qa/synthetic-avd-postboot.py',
                   'app/src/main/AndroidManifest.xml','tools/qa/preflight.py','.github/workflows/native-synthetic-qa.yml',
                   'tools/web-assets/candidate/README.md','qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTest.java',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java',
                   'tools/qa/verify-notebook-canvas-resource.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json')
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
                x=lock()
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,m)
            for key in forbidden:
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        report='tools/qa/test-native-lane.py'
        self.assertEqual(m['reviewed_native172_format_field_seal_control_delta'][report]['before'],m['reviewed_native172_action_provenance_seal_control_delta'][report]['after'])
        self.assertFalse(set(m['reviewed_epub_replace_label_product_delta'])&set(m['reviewed_epub_replace_field_qa_delta']))
        self.assertEqual(lock()['source_sha256']['tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json'],'11f9c9d709cd039f0fd25e41552d69ae692368430655f9f6cce57eab8c50e8f0')
    def test_native172_picker_input_exact_layers(self):
        revisions=(('reviewed_epub_image_picker_input_qa_delta',3),('reviewed_native172_format_picker_seal_control_delta',1))
        forbidden=('extra.txt','tools/qa/run-public-qa.sh','tools/qa/run-native-public-qa.sh','tools/qa/synthetic-avd-postboot.py',
                   'app/src/main/AndroidManifest.xml','app/src/main/java/org/example/officeshell/EpubPanel.kt','tools/qa/preflight.py',
                   '.github/workflows/native-synthetic-qa.yml','tools/web-assets/candidate/README.md',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTest.java',
                   'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubPdfUiTest.java',
                   'tools/qa/verify-notebook-canvas-resource.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json')
        for revision,count in revisions:
            self.assertEqual(len(m[revision]),count)
            for key,entry in m[revision].items():
                for side in ('before','after'):
                    bad=copy.deepcopy(m);x=lock();bad[revision][key][side]='0'*64
                    if side=='after':x['source_sha256'][key]='0'*64
                    with self.assertRaises(ValueError):lane.validate(x,bad)
                bad=copy.deepcopy(m);x=lock();del bad[revision][key]
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,bad)
                x=lock()
                if entry['before'] is None:del x['source_sha256'][key]
                else:x['source_sha256'][key]=entry['before']
                with self.assertRaises(ValueError):lane.validate(x,m)
            for key in forbidden:
                bad=copy.deepcopy(m);x=lock();bad[revision][key]={'before':x['source_sha256'].get(key),'after':'0'*64};x['source_sha256'][key]='0'*64
                with self.assertRaises(ValueError):lane.validate(x,bad)
            bad=copy.deepcopy(m);del bad[revision]
            with self.assertRaises(ValueError):lane.validate(lock(),bad)
        image='qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java'
        report='tools/qa/test-native-lane.py'
        self.assertEqual(m['reviewed_epub_image_picker_input_qa_delta'][image]['before'],m['reviewed_epub_image_action_qa_delta'][image]['after'])
        self.assertEqual(m['reviewed_native172_format_picker_seal_control_delta'][report]['before'],m['reviewed_native172_format_field_seal_control_delta'][report]['after'])
        self.assertFalse(set(m['reviewed_epub_image_picker_input_qa_delta'])&set(m['reviewed_epub_replace_field_qa_delta']))
        self.assertEqual(lock()['source_sha256']['tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json'],'11f9c9d709cd039f0fd25e41552d69ae692368430655f9f6cce57eab8c50e8f0')
    def test_xlsx_only_one_exact_output_change(self):
        revision='reviewed_xlsx_short_height_output_delta';self.assertEqual(len(m[revision]),1)
        name,entry=next(iter(m[revision].items()));self.assertEqual(name,'sheet/assets/index-BtshtH98.css')
        for side in ('before','after'):
            bad=copy.deepcopy(m);x=lock();bad[revision][name][side]='0'*64
            if side=='after':x['outputs']['web'][name]='0'*64
            else:bad['baseline_outputs']['web'][name]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        x=lock();x['outputs']['web'][name]=entry['before']
        with self.assertRaises(ValueError):lane.validate(x,m)
        for kind,key in (('web','ods/assets/index-BtshtH98.css'),('web',next(k for k in m['baseline_outputs']['web'] if k.startswith('docx/'))),('pdf',next(iter(m['baseline_outputs']['pdf']))),('deck',next(iter(m['baseline_outputs']['deck'])))):
            x=lock();x['outputs'][kind][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,m)
            bad=copy.deepcopy(m);bad['baseline_outputs'][kind][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);x=lock();bad[revision]['ods/assets/index-BtshtH98.css']={'before':entry['before'],'after':entry['after']};x['outputs']['web']['ods/assets/index-BtshtH98.css']=entry['after']
        with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);del bad[revision]
        with self.assertRaises(ValueError):lane.validate(lock(),bad)
    def test_xlsx_document_root_same_exact_output_revision_only(self):
        revision='reviewed_xlsx_document_root_output_delta';self.assertEqual(len(m[revision]),1)
        name,entry=next(iter(m[revision].items()));self.assertEqual(name,'sheet/assets/index-BtshtH98.css')
        self.assertEqual(entry['before'],m['reviewed_xlsx_short_height_output_delta'][name]['after'])
        for side in ('before','after'):
            bad=copy.deepcopy(m);x=lock();bad[revision][name][side]='0'*64
            if side=='before':bad['reviewed_xlsx_short_height_output_delta'][name]['after']='0'*64
            else:x['outputs']['web'][name]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,bad)
        x=lock();x['outputs']['web'][name]=entry['before']
        with self.assertRaises(ValueError):lane.validate(x,m)
        for kind,key in (('web','ods/assets/index-BtshtH98.css'),('web',next(k for k in m['baseline_outputs']['web'] if k.startswith('docx/'))),('pdf',next(iter(m['baseline_outputs']['pdf']))),('deck',next(iter(m['baseline_outputs']['deck'])))):
            x=lock();x['outputs'][kind][key]='0'*64
            with self.assertRaises(ValueError):lane.validate(x,m)
        bad=copy.deepcopy(m);x=lock();other='ods/assets/index-BtshtH98.css'
        bad[revision][other]={'before':x['outputs']['web'][other],'after':entry['after']};x['outputs']['web'][other]=entry['after']
        with self.assertRaises(ValueError):lane.validate(x,bad)
        bad=copy.deepcopy(m);del bad[revision]
        with self.assertRaises(ValueError):lane.validate(lock(),bad)
class Jvm(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup);self.root=Path(self.temp.name)
        self.baseline=HERE/'observed/JVM-TEST-INVENTORY.json';self.native=HERE/'observed/NATIVE-JVM-TEST-INVENTORY.json'
        self.expected=sorted(jvm.inventory(self.baseline,self.native));self.xml=self.root/'TEST-native.xml'
    def write_cases(self,cases,**attributes):
        suite=ET.Element('testsuite',dict(tests=str(len(cases)),failures='0',errors='0',skipped='0')|attributes)
        for c,n in cases:ET.SubElement(suite,'testcase',classname=c,name=n)
        ET.ElementTree(suite).write(self.xml);return suite
    def test_exact_172_preserves_166_159_155_152_134_131_128_125_120_and_legacy_117_exclusions(self):
        baseline=json.loads(self.baseline.read_bytes());native=json.loads(self.native.read_bytes())
        self.assertEqual(len(baseline['expected']),117);self.assertEqual(len(native['expected']),172)
        self.assertEqual({tuple(x) for x in native['expected']}-{tuple(x) for x in baseline['expected']},jvm.ADDITIONS)
        self.assertEqual(len(jvm.RECOVERY_ADDITIONS),3);self.assertEqual(len(jvm.EPUB_SAVE_ADDITIONS),5);self.assertEqual(len(jvm.XLSX_PHASE_ADDITIONS),3);self.assertEqual(len(jvm.XLSX_SURFACE_ADDITIONS),3);self.assertEqual(len(jvm.XLSX_ZERO_HEIGHT_ADDITIONS),3);self.assertEqual(len(jvm.SUPPLEMENTAL_ADDITIONS),21)
        prior166={tuple(x) for x in native['expected']}-jvm.NOTEBOOK_ADAPTIVE_ADDITIONS
        self.assertEqual(len(jvm.NOTEBOOK_ADAPTIVE_ADDITIONS),6)
        prior166_bytes=(json.dumps({'expected':[list(x) for x in sorted(prior166)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(prior166_bytes).hexdigest(),'d779ac03e47978adf453a2731914e660c12ef3159db539ceb293e3597fecc185')
        prior159=prior166-jvm.NATIVE_REGRESSION_ADDITIONS
        self.assertEqual(len(jvm.NATIVE_REGRESSION_ADDITIONS),7)
        prior159_bytes=(json.dumps({'expected':[list(x) for x in sorted(prior159)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(prior159_bytes).hexdigest(),'557117602af8d9a39b610c5f0868036828432a126b1b73f2ea4f9168adfecdb9')
        prior155=prior159-jvm.XLSX_STRUCTURAL_ADDITIONS
        self.assertEqual(len(jvm.XLSX_STRUCTURAL_ADDITIONS),4)
        prior155_bytes=(json.dumps({'expected':[list(x) for x in sorted(prior155)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(prior155_bytes).hexdigest(),'3ee648b1eac8084f3d3c4e4e2ad05283898139822a6f2a715d6855dd1ce64b96')
        chain=prior155-jvm.SUPPLEMENTAL_ADDITIONS
        chain_bytes=(json.dumps({'expected':[list(x) for x in sorted(chain)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(chain_bytes).hexdigest(),'c89566a45d2d53ba5409b43c09ddd092e4a9e09c7efad1ee66281e1b8f35bf5c')
        sibling=prior155-jvm.XLSX_ZERO_HEIGHT_ADDITIONS
        sibling_bytes=(json.dumps({'expected':[list(x) for x in sorted(sibling)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(sibling_bytes).hexdigest(),'7f14b7c7dbb90972e692781d159873ef28000d198d29a846bc797689df4cc3b9')
        surface=chain-jvm.XLSX_ZERO_HEIGHT_ADDITIONS
        self.assertEqual(surface,{tuple(x) for x in baseline['expected']}|jvm.RECOVERY_ADDITIONS|jvm.EPUB_SAVE_ADDITIONS|jvm.XLSX_PHASE_ADDITIONS|jvm.XLSX_SURFACE_ADDITIONS)
        surface_bytes=(json.dumps({'expected':[list(x) for x in sorted(surface)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(surface_bytes).hexdigest(),'376bb146a0bc0fbadecec9e86415927d3aba221de079b7628da707a662b229fc')
        phase=surface-jvm.XLSX_SURFACE_ADDITIONS
        self.assertEqual(phase,{tuple(x) for x in baseline['expected']}|jvm.RECOVERY_ADDITIONS|jvm.EPUB_SAVE_ADDITIONS|jvm.XLSX_PHASE_ADDITIONS)
        phase_bytes=(json.dumps({'expected':[list(x) for x in sorted(phase)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(phase_bytes).hexdigest(),'d5329d61e15ae5bfb87444faaccec76fd8266e350cf8385bd13b6941e322867f')
        prior=phase-jvm.XLSX_PHASE_ADDITIONS
        self.assertEqual(prior,{tuple(x) for x in baseline['expected']}|jvm.RECOVERY_ADDITIONS|jvm.EPUB_SAVE_ADDITIONS)
        prior_bytes=(json.dumps({'expected':[list(x) for x in sorted(prior)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(prior_bytes).hexdigest(),'942e8dbf64d913aeacaa86937110821b386374c3e93b4405ffb85ae3cf6293a9')
        previous=prior-jvm.EPUB_SAVE_ADDITIONS
        self.assertEqual(previous,{tuple(x) for x in baseline['expected']}|jvm.RECOVERY_ADDITIONS)
        previous_bytes=(json.dumps({'expected':[list(x) for x in sorted(previous)],'omitted_browser_fixture_tests':native['omitted_browser_fixture_tests']},indent=2)+'\n').encode()
        self.assertEqual(hashlib.sha256(previous_bytes).hexdigest(),'08dbf895a173dabcfe8af678192f8048b5190c9fda2fdd450e5024a26cc4ec1c')
        self.assertEqual(baseline['omitted_browser_fixture_tests'],native['omitted_browser_fixture_tests']);self.assertEqual(len(baseline['omitted_browser_fixture_tests']),2)
        self.write_cases(self.expected);self.assertEqual(jvm.verify(self.root,self.baseline,self.native),172)
    def test_wrong_inventory_names_and_counts_refused(self):
        for rows in (self.expected[:-1],self.expected+[("extra","case")],self.expected[:-1]+[("substituted","case")],self.expected[:-1]+self.expected[:1]):
            self.write_cases(rows)
            with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        for rows in ([x for x in self.expected if x not in jvm.NOTEBOOK_ADAPTIVE_ADDITIONS],[x for x in self.expected if x not in jvm.NATIVE_REGRESSION_ADDITIONS],[x for x in self.expected if x not in jvm.XLSX_STRUCTURAL_ADDITIONS],[x for x in self.expected if x not in jvm.SUPPLEMENTAL_ADDITIONS],[x for x in self.expected if x not in jvm.XLSX_ZERO_HEIGHT_ADDITIONS],[x for x in self.expected if x not in (jvm.XLSX_SURFACE_ADDITIONS|jvm.XLSX_ZERO_HEIGHT_ADDITIONS)],[x for x in self.expected if x not in jvm.XLSX_SURFACE_ADDITIONS],[x for x in self.expected if x not in jvm.XLSX_PHASE_ADDITIONS],[x for x in self.expected if x not in jvm.EPUB_SAVE_ADDITIONS],[x for x in self.expected if x not in jvm.ADDITIONS]):
            self.write_cases(rows)
            with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        for wrong in ('117','120','125','128','131','134','152','155','159','162','166'):
            self.write_cases(self.expected,tests=wrong)
            with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        self.write_cases(self.expected,skipped='1')
        with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        self.write_cases(self.expected,failures='1')
        with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        suite=self.write_cases(self.expected);ET.SubElement(suite.find('testcase'),'skipped');ET.ElementTree(suite).write(self.xml)
        with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
        self.write_cases(self.expected);shutil.copyfile(self.xml,self.root/'TEST-duplicate.xml')
        with self.assertRaises(ValueError):jvm.verify(self.root,self.baseline,self.native)
    def test_substitute_or_tamper_inventory(self):
        self.write_cases(self.expected)
        for source,other in ((self.native,self.baseline),(self.baseline,self.native)):
            fake=self.root/'fake.json';data=json.loads(source.read_bytes());data['expected'][0]=['substituted','case'];fake.write_text(json.dumps(data))
            with self.assertRaises(ValueError):jvm.inventory(other,fake) if source==self.native else jvm.inventory(fake,other)
            fake.write_bytes(source.read_bytes()+b'\n')
            with self.assertRaises(ValueError):jvm.inventory(other,fake) if source==self.native else jvm.inventory(fake,other)
        with self.assertRaises(ValueError):jvm.inventory(self.baseline,self.baseline)
        with self.assertRaises(ValueError):jvm.inventory(self.native,self.native)
class Asset(unittest.TestCase):
    def setUp(self):self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup);self.p=Path(self.temp.name);self.apk=self.p/'fake-test.apk';self.want=assets.expected(NF)
    def fake(self,alter=None):
        with zipfile.ZipFile(self.apk,'w') as z:
            z.writestr('classes.dex',b'not an APK; synthetic ZIP gate test only')
            for k in self.want:
                if alter=='missing' and k.endswith('fake.pdf'):continue
                raw=(GENERATED/k.removeprefix('assets/')).read_bytes()
                if alter=='changed' and k.endswith('fake.pdf'):raw=b'bad'
                z.writestr(k,raw)
            if alter=='extra':z.writestr('assets/extra.txt',b'x')
            if alter=='duplicate':
                with warnings.catch_warnings():warnings.simplefilter('ignore');z.writestr('assets/office-rich.docx',b'x')
    def test_exact(self):self.fake();assets.verify(self.apk,NF)
    def test_negatives(self):
        for a in ('missing','extra','changed','duplicate'):
            self.fake(a)
            with self.assertRaises(ValueError):assets.verify(self.apk,NF)
    def test_export_inventory(self):
        p=self.p/'exports';p.mkdir();(p/'epub-output.epub').write_bytes(b'test');(p/'pdf-output.pdf').write_bytes(b'test');assets.verify_exports(p)
        (p/'extra').write_bytes(b'x')
        with self.assertRaises(ValueError):assets.verify_exports(p)
        (p/'extra').unlink();(p/'epub-output.epub').unlink();(p/'epub-output.epub').symlink_to(p/'pdf-output.pdf')
        with self.assertRaises(ValueError):assets.verify_exports(p)
class Static(unittest.TestCase):
    def test_workflow(self):
        t=(HERE.parent.parent/'.github/workflows/native-synthetic-qa.yml').read_text()
        for text in ('workflow_dispatch:','refs/heads/qa/native-runtime','runs-on: ubuntu-24.04','timeout-minutes: 90','contents: read','persist-credentials: false','actions/checkout@34e114876b0b11c390a56381ad16ebd13914f8d5','run-native-public-qa.sh','NOTEBOOK','FORMAT'):self.assertIn(text,t)
        for text in ('push:','pull_request:','schedule:','upload-artifact','integrated-runtime','self-hosted'):self.assertNotIn(text,t)
        self.assertEqual(hashlib.sha256(t.encode()).hexdigest(),'a69b2d6fa19fcfa978a92ad69ad20f75027145e42517e2fbf018a541c20a5876')
        self.assertEqual(t.count('          - XLSX_STRUCTURAL\n'),1)
        self.assertEqual(t.count('|| "$COHORT" == XLSX_STRUCTURAL ]]'),1)
        self.assertIn('  queue: max\n',t)
    def test_shell(self):
        p=HERE/'run-native-public-qa.sh';subprocess.run(['bash','-n',str(p)],check=True);s=p.read_text()
        self.assertEqual(s.count(' shell am instrument '),1);self.assertEqual(s.count('-avd office-synthetic -accel on'),1)
        for text in ('refs/heads/qa/native-runtime','verify-native-lane-source.py','verify-native-runner-assets.py','preflight.py" review','--dependency-verification=strict','check-provider-sdk-licenses.py','qa-work-deadline.sh','host_export_verified','onb_in_device_verified','verify-epub-pdf-results.py','PASSED_JVM" == 172','PASSED_JVM=172','/ 172 (2 browser-fixture tests outside scope)','verify-native-jvm-results.py app/build/test-results/testDebugUnitTest tools/qa/observed/JVM-TEST-INVENTORY.json tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json','verify-apk-assets.py','synthetic-avd-postboot.py','qa_bounded "$NATIVE_CAP"','QA_CLEANUP1'):self.assertIn(text,s)
        for text in ('run_runtime docx','run_runtime saf','settings put','sdkmanager --licenses','--dependency-verification=off','refs/heads/qa/integrated-runtime'):self.assertNotIn(text,s)
class RunnerTail(unittest.TestCase):
    """Exercise actual native runtime tail with fake adb and real parser; never launch a device."""
    def raw(self,cohort):
        q=NF/'verify-instrumentation.py';sp=importlib.util.spec_from_file_location('currentparser',q);v=importlib.util.module_from_spec(sp);sp.loader.exec_module(v)
        k=v.NOTEBOOK if cohort=='NOTEBOOK' else v.FORMAT
        def bundle(values,code):return ''.join(f'INSTRUMENTATION_STATUS: {a}={b}\n' for a,b in values.items())+f'INSTRUMENTATION_STATUS_CODE: {code}\n'
        def trace(n,event,stage):return bundle(dict(office_protocol='OFFICE_QA1',office_group=v.group(k),office_case=n,office_event=event,office_stage=stage,office_reason='NONE'),2)
        raw=''
        for n,seq in v.SEQUENCES[k].items():raw+=bundle({'class':k,'test':n},1)+trace(n,'BEGIN',seq[0])+''.join(trace(n,'STAGE',s) for s in seq[1:])+trace(n,'PASS',seq[-1])+bundle({'class':k,'test':n},0)
        return k,raw+f'OK ({len(v.SEQUENCES[k])} tests)\nINSTRUMENTATION_CODE: -1\n'
    def run_tail(self,cohort,rc=0,broken=False,jvm_count=172):
        k,raw=self.raw(cohort)
        if broken:raw=raw.replace('office_event=PASS','office_event=UNKNOWN',1)
        with tempfile.TemporaryDirectory() as td:
            d=Path(td);work=d/'work';work.mkdir();tools=d/'tools'/'qa';tools.mkdir(parents=True)
            for name in ('verify-instrumentation.py','verify-native-format-fixtures.py','verify-epub-pdf-results.py','NATIVE-FORMAT-FIXTURE-SHA256.json'):shutil.copyfile(NF/name,tools/name)
            shutil.copyfile(HERE/'verify-native-runner-assets.py',tools/'verify-native-runner-assets.py');(work/'fake-raw').write_text(raw)
            script=(HERE/'run-native-public-qa.sh').read_text();tail=script[script.index('PHASE=native_runtime\n'):]
            prefix="""set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; }; qa_substage(){ :; }; qa_budget_check(){ :; }
qa_bounded(){ shift; if [[ "$1" == /fake/adb ]];then
 if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then cat "$WORK/fake-raw";return "$FAKE_RC";fi
 if [[ "$4" == pull ]];then printf 'synthetic invalid output, not APK data' >"$6";return 0;fi
 return 9
 fi; "$@"; }
"""
            env=dict(os.environ,COHORT=cohort,NATIVE_CLASS=k,NATIVE_TOTAL='2' if cohort=='NOTEBOOK' else '5',NATIVE_CAP='600' if cohort=='NOTEBOOK' else '900',WORK=str(work),LOG=str(work/'log'),ADB='/fake/adb',APP_SHA='a'*64,APP_SIGNER='b'*64,FAKE_RC=str(rc),PY=sys.executable,NATIVE_FIXTURES=str(GENERATED/'format-fixtures'),FIXTURE=str(GENERATED/'office-rich.docx'),ORIGINAL_SHA=assets.ORIGINAL,PASSED_JVM=str(jvm_count),NATIVE_INDEPENDENT='not_run',PASSED_NATIVE='0',STATUS='FAILED',PYTHONDONTWRITEBYTECODE='1')
            return subprocess.run(['bash','-c',prefix+tail+'\nprintf "%s:%s:%s\\n" "$STATUS" "$PASSED_NATIVE" "$NATIVE_INDEPENDENT"'],cwd=d,env=env,capture_output=True,text=True,timeout=20)
    def test_notebook_fake_trace_only(self):
        p=self.run_tail('NOTEBOOK');self.assertEqual(p.returncode,0);self.assertEqual(p.stdout.strip(),'PASS:2:onb_in_device_verified')
        # Fake trace verifies wrapper wiring only, NOT notebook or Android behavior.
    def test_prior_jvm_count_cannot_pass_even_with_valid_native_trace(self):
        for jvm_count in (166,162,159,155,152,134,131,128,125,120,117,0):
            p=self.run_tail('NOTEBOOK',jvm_count=jvm_count);self.assertNotEqual(p.returncode,0);self.assertNotIn('PASS:',p.stdout)
    def test_nonzero_and_bad_trace(self):
        for rc,broken in ((124,False),(1,False),(0,True)):
            p=self.run_tail('NOTEBOOK',rc,broken);self.assertNotEqual(p.returncode,0);self.assertNotIn('PASS:',p.stdout)
    def test_format_fake_trace_bad_actual_exports_refused(self):
        p=self.run_tail('FORMAT');self.assertNotEqual(p.returncode,0);self.assertNotIn('PASS:',p.stdout)
if __name__=='__main__':unittest.main()

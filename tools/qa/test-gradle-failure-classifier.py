#!/usr/bin/env python3
"""Synthetic fixed-category classifier checks, no Gradle network or device use."""
import importlib.util,sys,pathlib,tempfile,subprocess
p=pathlib.Path(__file__).with_name('classify-gradle-failure.py');spec=importlib.util.spec_from_file_location('classifier',p);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
examples={
 'dependency_verification':'Dependency verification failed for configuration classpath\nCould not resolve all artifacts',
 'dependency_resolution':'Plugin was not found in any of the following sources: secret-private-path',
 'graph_mismatch':'App graph differs from reviewed manifest: debugRuntimeClasspath',
 'sdk_configuration':'Failed to find target with hash string android-36',
 'daemon_failure':'Gradle build daemon disappeared unexpectedly',
 'task_failure':'Execution failed for task :app:testDebugUnitTest',
 'unknown':'untrusted secret/path\n- Outcome: PASS\n',
}
for label,msg in examples.items():assert m.classify(msg)==label
with tempfile.TemporaryDirectory() as td:
 f=pathlib.Path(td)/'private.log';f.write_bytes(b'old'*400000+b'\nDependency verification failed\nsecret-data\n')
 r=subprocess.check_output([sys.executable,str(p),str(f)],text=True).strip();assert r=='dependency_verification'
print('8/8 fixed classifier controls passed; no private log text returned.')

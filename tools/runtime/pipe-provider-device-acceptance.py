"""Bounded synthetic provider instrumentation on the already verified ephemeral QA emulator."""
import argparse, re, subprocess, os, time
from pathlib import Path

APP='org.example.officeshell.office'
HARNESS='qa.officeshell.labqa.junit'
RUNNER=HARNESS+'/qa.officeshell.labqa.OwnerBuildJUnitRunner'
TEST_CLASS='qa.officeshell.labqa.UnknownSizePipeInstrumentationTest'
METHODS=('ordinaryDownloadsAndPipeUseIdenticalFixtureBytes',
         'validDocxSelectedInStockFilesOpensExactVisibleContent',
         'malformedZipFullyDeliveredThroughFilesIsRefusedWithExactLabel',
         'signalledPartialPipeDeliveryIsNotTreatedAsMalformedArchive')

def passed(text,method,exitcode):
    if exitcode != 0 or 'FAILURES!!!' in text or 'INSTRUMENTATION_FAILED' in text or 'shortMsg=' in text:
        return False
    if re.findall(r'^INSTRUMENTATION_CODE: (-?\d+)\s*$',text,re.M)!=['-1']:
        return False
    if re.findall(r'^INSTRUMENTATION_STATUS_CODE: (-?\d+)\s*$',text,re.M)!=['1','0']:
        return False
    if re.findall(r'^INSTRUMENTATION_STATUS: test=(\S+)\s*$',text,re.M)!=[method,method]:
        return False
    if re.findall(r'^INSTRUMENTATION_STATUS: class=(\S+)\s*$',text,re.M)!=[TEST_CLASS,TEST_CLASS]:
        return False
    return bool(re.search(r'^OK \(1 test\)\s*$', text, re.M))

def run(args, timeout=20):
    return subprocess.run(args,capture_output=True,text=True,timeout=timeout)

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--adb',required=True)
    p.add_argument('--candidate-sha',required=True)
    p.add_argument('--harness-sha',required=True)
    p.add_argument('--signer-sha',required=True)
    p.add_argument('--budget',required=True,type=int)
    p.add_argument('--out',required=True,type=Path)
    a=p.parse_args()
    if os.environ.get('GITHUB_ACTIONS')!='true' or os.environ.get('GITHUB_REPOSITORY')!='leo-bit5567/Offline-Office-Android-QA' or os.environ.get('PUBLIC_QA_ACK')!='PUBLIC-SYNTHETIC-APK-QA-STANDARD-RUNNER-ONLY':
        raise SystemExit('Not the explicitly approved ephemeral public QA job')
    if not all(re.fullmatch('[0-9a-f]{64}',x) for x in (a.candidate_sha,a.harness_sha,a.signer_sha)) or not 1<=a.budget<=300:
        raise SystemExit('Invalid exact synthetic QA receipt or budget')
    a.out.mkdir(exist_ok=False,parents=True)
    adb=[a.adb,'-s','emulator-5554']
    def checked(*args,timeout=20):
        q=run(adb+list(args),timeout)
        if q.returncode:raise RuntimeError('adb prerequisite failed')
        return q.stdout.strip()
    if checked('shell','getprop','ro.kernel.qemu')!='1' or 'x86_64' not in checked('shell','getprop','ro.product.cpu.abilist'):
        raise SystemExit('Not a synthetic x86_64 emulator')
    for package,digest in ((APP,a.candidate_sha),(HARNESS,a.harness_sha)):
        loc=checked('shell','pm','path',package).splitlines()
        if len(loc)!=1 or not loc[0].startswith('package:/data/app/'):
            raise SystemExit('Missing exact isolated synthetic APK')
        if checked('shell','sha256sum',loc[0].removeprefix('package:')).split()[0]!=digest:
            raise SystemExit('Installed synthetic APK digest differs')
    deadline=time.monotonic()+a.budget
    ok=True
    for method in METHODS:
        remaining=min(75,int(deadline-time.monotonic()))
        if remaining < 10:
            print(f'provider {method}: unrun (budget)')
            ok=False
            continue
        try:
            # Only these verified, disposable product and QA package identities are cleared.
            for package in (APP,HARNESS):
                if checked('shell','pm','clear',package,timeout=min(15,remaining))!='Success':
                    raise RuntimeError('Synthetic app state could not be cleared')
            remaining=min(75,int(deadline-time.monotonic()))
            if remaining<5:raise TimeoutError('No remaining time')
            q=run(adb+['shell','am','instrument','-w','-r','-e','class',
                       TEST_CLASS+'#'+method,'-e','expectedSha',a.candidate_sha,
                       '-e','expectedSignerSha',a.signer_sha,RUNNER],remaining)
            raw=q.stdout+'\n'+q.stderr
            (a.out/(method+'.txt')).write_text(raw)
            success=passed(raw,method,q.returncode)
        except (RuntimeError,TimeoutError,subprocess.TimeoutExpired):
            success=False
        print(f'provider {method}: '+('PASS' if success else 'FAIL_OR_UNVERIFIED'))
        ok &= success
    raise SystemExit(0 if ok else 1)

if __name__=='__main__':main()

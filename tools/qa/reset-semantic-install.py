#!/usr/bin/env python3
"""Fresh two-package reset only on the same privately owned synthetic AVD; no other devices/packages."""
import hashlib,importlib.util,json,os,re,subprocess,sys,tempfile
from pathlib import Path
HERE=Path(__file__).parent
spec=importlib.util.spec_from_file_location('postboot',HERE/'synthetic-avd-postboot.py');post=importlib.util.module_from_spec(spec);sys.modules[spec.name]=post;spec.loader.exec_module(post)
APP='org.example.officeshell.office.qa';TEST='qa.officeshell.labqa.junit';SERIAL='emulator-5554'
HEX=re.compile('[0-9a-f]{64}');BOOT=re.compile('[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}')
MODES={'complete verified\n':'offline','complete verified'+post.RADIO_PROOF+'\n':'airplane','complete verified'+post.RADIO_UNKNOWN_PROOF+'\n':'airplane'}
class Refused(Exception):pass
# Only these fixed guard names may leave the private helper capture.
IDENTITY_GUARDS={'process_start','guest_identity','guest_user','guest_boot','guest_same','process_same'}
HOST_GUARDS={'host_app_digest','host_test_digest'}
MODE_GUARDS={'mode_file','mode_value'}
PRESENT_GUARDS={'package_known','package_present','package_path','package_hash'}
ABSENT_GUARDS={'package_known','package_absent'}
SCOPE_GUARDS={
    'cli':{'arguments','adb_path','work_path','environment','input_identity'},
    'snapshot':HOST_GUARDS|MODE_GUARDS|(IDENTITY_GUARDS-{'guest_same'})|{'origin_create'},
    'reset_origin':MODE_GUARDS|{'origin_file','offline_status_absent','origin_record','origin_mode'},
    'preflight':HOST_GUARDS|IDENTITY_GUARDS|{'offline_verify'},
    'prior_app':IDENTITY_GUARDS|PRESENT_GUARDS,
    'prior_test':IDENTITY_GUARDS|PRESENT_GUARDS,
    'stop_app':IDENTITY_GUARDS|{'force_stop'},
    'stop_test':IDENTITY_GUARDS|{'force_stop'},
    'pid_app':IDENTITY_GUARDS|{'pid_absence'},
    'pid_test':IDENTITY_GUARDS|{'pid_absence'},
    'remove_app':IDENTITY_GUARDS|ABSENT_GUARDS|{'uninstall'},
    'remove_test':IDENTITY_GUARDS|ABSENT_GUARDS|{'uninstall'},
    'between':IDENTITY_GUARDS|HOST_GUARDS|{'offline_verify'},
    'install_app':IDENTITY_GUARDS|PRESENT_GUARDS|ABSENT_GUARDS|{'install'},
    'install_test':IDENTITY_GUARDS|PRESENT_GUARDS|ABSENT_GUARDS|{'install'},
    'final':IDENTITY_GUARDS|HOST_GUARDS|{'offline_verify'},
    'final_app':IDENTITY_GUARDS|PRESENT_GUARDS,
    'final_test':IDENTITY_GUARDS|PRESENT_GUARDS,
    'last_identity':IDENTITY_GUARDS,
}
VERIFIED='Synthetic semantic installation identity verified'
REFUSED='Synthetic semantic installation refused: '
class Diagnostic:
    def __init__(self):self.scope='cli';self.guard='arguments'
    def phase(self,scope):self.scope=scope
    def at(self,guard):self.guard=guard
    def refusal(self):
        if self.guard not in SCOPE_GUARDS.get(self.scope,()):return REFUSED+'unavailable'
        return REFUSED+self.scope+'/'+self.guard

def report_value(path,kind):
    try:
        if not safe(path) or not 0<path.stat().st_size<=512:return 'unavailable'
        with path.open('rb') as f:raw=f.read(513)
        # This is a diagnostic marker, not a claim about the child exit code.
        if raw==(VERIFIED+'\n').encode('ascii'):return 'no_refusal_marker'
        if len(raw)>512:return 'unavailable'
        m=re.fullmatch(rb'Synthetic semantic installation refused: ([a-z_]+)/([a-z_]+)\n',raw)
        if m is None:return 'unavailable'
        scope,guard=(x.decode('ascii') for x in m.groups())
        permitted=scope in {'cli','snapshot'} if kind=='snapshot' else scope!='snapshot'
        return 'refused '+scope+'/'+guard if permitted and guard in SCOPE_GUARDS.get(scope,()) else 'unavailable'
    except (OSError,ValueError):return 'unavailable'

def report(snapshot,reset):
    # No raw helper output, process IDs, APK paths, hashes or guest identity.
    return '- Supplemental semantic reset diagnostics: snapshot '+report_value(snapshot,'snapshot')+'; reset '+report_value(reset,'reset')

def need(ok):
    if not ok:raise Refused()
def safe(p):return p.is_file() and not p.is_symlink() and not any(x.is_symlink() for x in p.parents) and p.stat().st_nlink==1
def digest(p):
    need(safe(p) and 0<p.stat().st_size<=64*1024*1024)
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def proc_identity(pid):
    need(type(pid) is int and pid>1)
    root=Path('/proc')/str(pid);need(root.stat().st_uid==os.getuid());os.kill(pid,0)
    raw=(root/'stat').read_text();tail=raw.rsplit(')',1)[1].split();need(len(tail)>19 and tail[0]!='Z' and tail[19].isdigit());return tail[19]
def invoke(argv):
    # Only the fixed package install/uninstall calls receive a larger bound.
    if tuple(argv[3:4]) not in (('install',),('uninstall',)):return post.invoke(argv)
    try:
        with tempfile.TemporaryFile() as out,tempfile.TemporaryFile() as err:
            p=subprocess.run(argv,stdout=out,stderr=err,timeout=120,check=False)
            need(out.tell()<=4096 and err.tell()<=4096);out.seek(0);err.seek(0)
            return post.Reply(p.returncode,out.read().decode('utf-8','strict'),err.read().decode('utf-8','strict'))
    except (OSError,UnicodeError,subprocess.TimeoutExpired):return post.Reply(1,'','refused')
class Reset:
    def __init__(self,adb,work,pid,appsha,testsha,run=invoke,process=proc_identity,diagnostic=None):
        self.adb=adb;self.work=work;self.pid=pid;self.hashes={APP:appsha,TEST:testsha};self.run=run;self.process=process
        self.diag=diagnostic if diagnostic is not None else Diagnostic()
        self.apk={APP:work/'signing/app.apk',TEST:work/'signing/test.apk'}
        self.origin=work/'semantic-origin.json';self.offline_status=work/'semantic-postboot-status.txt';self.gate=post.Gate(adb,work/'semantic-webview.txt',self.offline_status,run=run)
    def command(self,*args):
        r=self.run([str(self.adb),'-s',SERIAL,*args]);need(post.Gate.clean(r));return r.out.splitlines()
    def identity(self,record=None):
        self.diag.at('process_start');start=self.process(self.pid)
        self.diag.at('guest_identity');need(self.gate.identity())
        self.diag.at('guest_user');need(self.command('shell','am','get-current-user')==['0'])
        self.diag.at('guest_boot');boot=self.command('shell','cat','/proc/sys/kernel/random/boot_id');need(len(boot)==1 and BOOT.fullmatch(boot[0]));seen={'pid':self.pid,'start':start,'boot':boot[0]}
        self.diag.at('guest_same')
        if record is not None:need(record==seen)
        self.diag.at('process_same');need(self.process(self.pid)==start);return seen
    def packages(self,pkg,present):
        self.diag.at('package_known');need(pkg in self.hashes)
        self.diag.at('package_present' if present else 'package_absent');listed=self.command('shell','pm','list','packages','--user','0',pkg)
        need(listed==(['package:'+pkg] if present else []))
        if present:
            self.diag.at('package_path');paths=self.command('shell','pm','path','--user','0',pkg)
            pat=r'package:(/data/app/(?:~~[A-Za-z0-9_=-]+/)?'+re.escape(pkg)+r'-[A-Za-z0-9_=-]+/base\.apk)'
            need(len(paths)==1);match=re.fullmatch(pat,paths[0]);need(match is not None);apk=match.group(1)
            self.diag.at('package_hash');out=self.command('shell','sha256sum',apk);need(len(out)==1 and out[0].split()==[self.hashes[pkg],apk])
    def host_apks(self):
        for pkg in (APP,TEST):
            self.diag.at('host_app_digest' if pkg==APP else 'host_test_digest');need(HEX.fullmatch(self.hashes[pkg]) and digest(self.apk[pkg])==self.hashes[pkg])
    def mode(self):
        self.diag.at('mode_file');p=self.work/'postboot-status.txt';need(safe(p) and 0<p.stat().st_size<=1024)
        self.diag.at('mode_value');value=p.read_text();need(value in MODES);return MODES[value]
    def offline(self,mode):
        # Read-only. No unlock, radio write/replay, airplane enable or mode fallback.
        self.diag.at('offline_verify')
        if mode=='offline':self.gate.offline(allow_airplane=False)
        elif mode=='airplane':self.gate.airplane_verify()
        else:need(False)
    def snapshot(self):
        self.diag.phase('snapshot');self.host_apks();mode=self.mode();record=self.identity()
        self.diag.at('origin_create')
        with self.origin.open('x') as f:json.dump({'identity':record,'mode':mode},f);f.flush();os.fsync(f.fileno())
    def execute(self):
        self.diag.phase('reset_origin');self.diag.at('origin_file');need(safe(self.origin) and 0<self.origin.stat().st_size<=1024)
        self.diag.at('offline_status_absent');need(not self.offline_status.exists() and not self.offline_status.is_symlink())
        self.diag.at('origin_record');record=json.loads(self.origin.read_text());need(type(record) is dict and set(record)=={'identity','mode'})
        current_mode=self.mode();self.diag.at('origin_mode');need(record['mode']==current_mode)
        identity=record['identity'];mode=record['mode'];self.diag.phase('preflight');self.host_apks();self.identity(identity);self.offline(mode)
        # Both original installed packages must be the exact prior signed APKs.
        for pkg in (APP,TEST):
            self.diag.phase('prior_app' if pkg==APP else 'prior_test');self.identity(identity);self.packages(pkg,True)
        for pkg in (APP,TEST):
            self.diag.phase('stop_app' if pkg==APP else 'stop_test');self.identity(identity);self.diag.at('force_stop');need(self.command('shell','am','force-stop',pkg)==[])
        for pkg in (APP,TEST):
            self.diag.phase('pid_app' if pkg==APP else 'pid_test');self.identity(identity);self.diag.at('pid_absence')
            r=self.run([str(self.adb),'-s',SERIAL,'shell','pidof',pkg]);need(r.code==1 and not r.out and not r.err)
        # The original pointer and SAF traces and any independent file are already
        # host-preserved. Only these two named synthetic packages are removed.
        # No -k or -r, no data retention, no retry after uncertain action.
        for pkg in (TEST,APP):
            self.diag.phase('remove_app' if pkg==APP else 'remove_test');self.identity(identity);self.diag.at('uninstall');need(self.command('uninstall',pkg)==['Success']);self.packages(pkg,False)
        self.diag.phase('between');self.identity(identity);self.offline(mode);self.host_apks()
        for pkg in (APP,TEST):
            self.diag.phase('install_app' if pkg==APP else 'install_test');self.identity(identity);self.packages(pkg,False)
            self.diag.at('install');need(self.command('install',str(self.apk[pkg])) in (['Success'],['Performing Streamed Install','Success']));self.packages(pkg,True)
        self.diag.phase('final');self.identity(identity);self.offline(mode);self.host_apks()
        for pkg in (APP,TEST):
            self.diag.phase('final_app' if pkg==APP else 'final_test');self.identity(identity);self.packages(pkg,True)
        self.diag.phase('last_identity');self.identity(identity)
def main():
    if __debug__ and len(sys.argv)==4 and sys.argv[1]=='report':
        print(report(Path(sys.argv[2]),Path(sys.argv[3])));return 0
    diag=Diagnostic()
    try:
        need(__debug__ and len(sys.argv)==7 and sys.argv[1] in ('snapshot','reset'))
        mode,adb,work,pid,appsha,testsha=sys.argv[1:];adb=Path(adb);work=Path(work)
        diag.at('adb_path');need(adb==Path(os.environ['ANDROID_HOME']).absolute()/'platform-tools/adb' and adb.is_file() and os.access(adb,os.X_OK) and not any(p.is_symlink() for p in (adb,*adb.parents)))
        diag.at('work_path');need(work.is_absolute() and work.is_dir() and not any(p.is_symlink() for p in (work,*work.parents)))
        diag.at('environment');need(Path(os.environ['ANDROID_AVD_HOME'])==work/'avd' and Path(os.environ['ANDROID_USER_HOME'])==work/'android-home' and Path(os.environ['HOME'])==work/'home')
        diag.at('input_identity');need(pid.isdecimal() and HEX.fullmatch(appsha) and HEX.fullmatch(testsha));r=Reset(adb,work,int(pid),appsha,testsha,diagnostic=diag)
        getattr(r, 'snapshot' if mode=='snapshot' else 'execute')();print(VERIFIED);return 0
    except (Refused,post.Refused,ValueError,TypeError,KeyError,OSError,IndexError):print(diag.refusal(),file=sys.stderr);return 1
if __name__=='__main__':sys.exit(main())

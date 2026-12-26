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
    def __init__(self,adb,work,pid,appsha,testsha,run=invoke,process=proc_identity):
        self.adb=adb;self.work=work;self.pid=pid;self.hashes={APP:appsha,TEST:testsha};self.run=run;self.process=process
        self.apk={APP:work/'signing/app.apk',TEST:work/'signing/test.apk'}
        self.origin=work/'semantic-origin.json';self.offline_status=work/'semantic-postboot-status.txt';self.gate=post.Gate(adb,work/'semantic-webview.txt',self.offline_status,run=run)
    def command(self,*args):
        r=self.run([str(self.adb),'-s',SERIAL,*args]);need(post.Gate.clean(r));return r.out.splitlines()
    def identity(self,record=None):
        start=self.process(self.pid);need(self.gate.identity());need(self.command('shell','am','get-current-user')==['0'])
        boot=self.command('shell','cat','/proc/sys/kernel/random/boot_id');need(len(boot)==1 and BOOT.fullmatch(boot[0]));seen={'pid':self.pid,'start':start,'boot':boot[0]}
        if record is not None:need(record==seen)
        need(self.process(self.pid)==start);return seen
    def packages(self,pkg,present):
        need(pkg in self.hashes)
        listed=self.command('shell','pm','list','packages','--user','0',pkg)
        need(listed==(['package:'+pkg] if present else []))
        if present:
            paths=self.command('shell','pm','path','--user','0',pkg)
            pat=r'package:(/data/app/(?:~~[A-Za-z0-9_=-]+/)?'+re.escape(pkg)+r'-[A-Za-z0-9_=-]+/base\.apk)'
            need(len(paths)==1);match=re.fullmatch(pat,paths[0]);need(match is not None);apk=match.group(1)
            out=self.command('shell','sha256sum',apk);need(len(out)==1 and out[0].split()==[self.hashes[pkg],apk])
    def host_apks(self):
        for pkg in (APP,TEST):need(HEX.fullmatch(self.hashes[pkg]) and digest(self.apk[pkg])==self.hashes[pkg])
    def mode(self):
        p=self.work/'postboot-status.txt';need(safe(p) and 0<p.stat().st_size<=1024)
        value=p.read_text();need(value in MODES);return MODES[value]
    def offline(self,mode):
        # Read-only. No unlock, radio write/replay, airplane enable or mode fallback.
        if mode=='offline':self.gate.offline(allow_airplane=False)
        elif mode=='airplane':self.gate.airplane_verify()
        else:need(False)
    def snapshot(self):
        self.host_apks();mode=self.mode();record=self.identity()
        with self.origin.open('x') as f:json.dump({'identity':record,'mode':mode},f);f.flush();os.fsync(f.fileno())
    def execute(self):
        need(safe(self.origin) and 0<self.origin.stat().st_size<=1024 and not self.offline_status.exists() and not self.offline_status.is_symlink())
        record=json.loads(self.origin.read_text());need(type(record) is dict and set(record)=={'identity','mode'} and record['mode']==self.mode())
        identity=record['identity'];mode=record['mode'];self.host_apks();self.identity(identity);self.offline(mode)
        # Both original installed packages must be the exact prior signed APKs.
        for pkg in (APP,TEST):self.identity(identity);self.packages(pkg,True)
        for pkg in (APP,TEST):
            self.identity(identity);need(self.command('shell','am','force-stop',pkg)==[])
        for pkg in (APP,TEST):
            self.identity(identity)
            r=self.run([str(self.adb),'-s',SERIAL,'shell','pidof',pkg]);need(r.code==1 and not r.out and not r.err)
        # The original pointer and SAF traces and any independent file are already
        # host-preserved. Only these two named synthetic packages are removed.
        # No -k or -r, no data retention, no retry after uncertain action.
        for pkg in (TEST,APP):
            self.identity(identity);need(self.command('uninstall',pkg)==['Success']);self.packages(pkg,False)
        self.identity(identity);self.offline(mode);self.host_apks()
        for pkg in (APP,TEST):
            self.identity(identity);self.packages(pkg,False)
            need(self.command('install',str(self.apk[pkg])) in (['Success'],['Performing Streamed Install','Success']));self.packages(pkg,True)
        self.identity(identity);self.offline(mode);self.host_apks()
        for pkg in (APP,TEST):self.identity(identity);self.packages(pkg,True)
        self.identity(identity)
def main():
    try:
        need(__debug__ and len(sys.argv)==7 and sys.argv[1] in ('snapshot','reset'))
        mode,adb,work,pid,appsha,testsha=sys.argv[1:];adb=Path(adb);work=Path(work)
        need(adb==Path(os.environ['ANDROID_HOME']).absolute()/'platform-tools/adb' and adb.is_file() and os.access(adb,os.X_OK) and not any(p.is_symlink() for p in (adb,*adb.parents)))
        need(work.is_absolute() and work.is_dir() and not any(p.is_symlink() for p in (work,*work.parents)))
        need(Path(os.environ['ANDROID_AVD_HOME'])==work/'avd' and Path(os.environ['ANDROID_USER_HOME'])==work/'android-home' and Path(os.environ['HOME'])==work/'home')
        need(pid.isdecimal() and HEX.fullmatch(appsha) and HEX.fullmatch(testsha));r=Reset(adb,work,int(pid),appsha,testsha)
        getattr(r, 'snapshot' if mode=='snapshot' else 'execute')();print('Synthetic semantic installation identity verified');return 0
    except (Refused,post.Refused,ValueError,TypeError,KeyError,OSError,IndexError):print('Synthetic semantic installation refused',file=sys.stderr);return 1
if __name__=='__main__':sys.exit(main())

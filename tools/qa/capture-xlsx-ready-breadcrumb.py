#!/usr/bin/env python3
"""Failure-only finite native XLSX breadcrumb on the same owned synthetic guest."""
import importlib.util,json,os,re,resource,subprocess,sys,tempfile
from pathlib import Path
HERE=Path(__file__).parent

def load(name,file):
    sp=importlib.util.spec_from_file_location(name,HERE/file);m=importlib.util.module_from_spec(sp);sys.modules[sp.name]=m;sp.loader.exec_module(m);return m
v=load('xlsx_ready_parser','verify-instrumentation.py');post=load('xlsx_ready_postboot','synthetic-avd-postboot.py')
APP='org.example.officeshell.office.qa';SERIAL='emulator-5554';CASE='actualXlsxNumericArabicRecalculateSaveCopyReopen';MAX=v.MAX_RAW
PHASES=v.NATIVE_STATES-{'NO_EVENTS','UNAVAILABLE','NOT_APPLICABLE'}
FAILURES=v.NATIVE_FAILURES-{'NONE','NO_EVENTS','UNAVAILABLE','NOT_APPLICABLE'}
FALLBACK={'NO_EVENTS','AMBIGUOUS','UNAVAILABLE'}
PID=re.compile('[1-9][0-9]{0,8}');BOOT=re.compile('[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}')
LOG=re.compile(r'[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}\.[0-9]{3}\s+([1-9][0-9]{0,8})\s+[1-9][0-9]{0,8}\s+([IW])\s+OfflineOfficeWeb:\s+XLSX (state|failure)=([A-Z_]+(?:_-?[0-9]{1,5})?)\s*')
class Refused(Exception):pass
def need(ok):
    if not ok:raise Refused()
def safe(p):return p.is_file() and not p.is_symlink() and not any(x.is_symlink() for x in p.parents) and p.stat().st_nlink==1

def eligible(work):
    raw=v.read_bounded(work/'native-test.txt',v.MAX_RAW);need(raw is not None)
    summary=v.summary_read(work/'native-summary.json',v.XLSX)
    need(summary==v.diagnose(raw,1,v.XLSX,0) and summary['command']=='OK' and summary['protocol']=='COMPLETE' and summary['result']=='TEST_FAILURE' and summary['passed']==0)
    need(summary['cases'][CASE]=={'state':'FAILED','stage':'XLSX_READY','reason':'XLSX_EDITOR_NOT_READY'})
    return True

def known_failure(value):
    if value in FAILURES-{'MAIN_LOAD','LOCAL_LOAD','LOCAL_HTTP'}:return value
    m=re.fullmatch(r'(MAIN_LOAD|LOCAL_LOAD|LOCAL_HTTP)_-?[0-9]{1,5}',value)
    return m[1] if m else None

def parse(raw,pid):
    if type(raw) is not str or len(raw)>MAX or not PID.fullmatch(pid):return ('UNAVAILABLE','UNAVAILABLE')
    state=None;failure=None
    for line in raw.splitlines():
        if 'OfflineOfficeWeb:' not in line or not re.search(r'OfflineOfficeWeb:\s*XLSX (?:state|failure)=',line):continue
        m=LOG.fullmatch(line)
        # Same live app PID and single coherent phase chain only. Unknown or
        # duplicated session evidence must never become a causal label.
        if not m or m[1]!=pid:return ('AMBIGUOUS','AMBIGUOUS')
        priority,event,value=m.group(2,3,4)
        if event=='failure':
            code=known_failure(value)
            if priority!='W' or code is None or failure is not None or state=='FAILED':return ('AMBIGUOUS','AMBIGUOUS')
            failure=code;continue
        if priority!='I' or value not in PHASES:return ('AMBIGUOUS','AMBIGUOUS')
        if value=='FAILED':
            if failure is None or state=='FAILED':return ('AMBIGUOUS','AMBIGUOUS')
        else:
            prior={'LOADING_MODULE':{None},'OPENING_DOCUMENT':{None,'LOADING_MODULE'},'WAITING_FOR_SURFACE':{'OPENING_DOCUMENT'},'READY':{'WAITING_FOR_SURFACE'}}
            if failure is not None or value not in prior or state not in prior[value]:return ('AMBIGUOUS','AMBIGUOUS')
        state=value
    if state is None:return ('AMBIGUOUS','AMBIGUOUS') if failure is not None else ('NO_EVENTS','NO_EVENTS')
    if failure is not None and state!='FAILED':return ('AMBIGUOUS','AMBIGUOUS')
    return state,failure or 'NONE'

def valid_pair(state,failure):
    return (state in FALLBACK and state==failure) or (state=='FAILED' and failure in FAILURES) or (state in PHASES-{'FAILED'} and failure=='NONE')

def host_identity(pid):
    need(type(pid) is int and pid>1);p=Path('/proc')/str(pid);need(p.stat().st_uid==os.getuid());os.kill(pid,0)
    tail=(p/'stat').read_text().rsplit(')',1)[1].split();need(len(tail)>19 and tail[0]!='Z' and tail[19].isdigit());return tail[19]

def bounded_log(argv,work):
    # No raw capture emitted to a summary, command log, artifact or persisted
    # path. Anonymous temporary files are strictly bounded and closed here.
    def cap():resource.setrlimit(resource.RLIMIT_FSIZE,(MAX+1,MAX+1))
    try:
        with tempfile.TemporaryFile(dir=work) as out,tempfile.TemporaryFile(dir=work) as err:
            p=subprocess.run(argv,stdout=out,stderr=err,timeout=15,check=False,preexec_fn=cap)
            need(p.returncode==0 and err.tell()==0 and out.tell()<=MAX);out.seek(0);return out.read(MAX+1).decode('utf-8','strict')
    except (OSError,UnicodeError,subprocess.TimeoutExpired):raise Refused()

class Capture:
    def __init__(self,adb,work,owner,run=post.invoke,process=host_identity,readlog=bounded_log):
        self.adb=adb;self.work=work;self.owner=owner;self.run=run;self.process=process;self.readlog=readlog
        self.gate=post.Gate(adb,work/'unused-xlsx-webview',work/'unused-xlsx-status',run=run)
    def call(self,*args):
        reply=self.run([str(self.adb),'-s',SERIAL,*args]);need(post.Gate.clean(reply));return reply.out.splitlines()
    def same_guest(self,start):
        need(self.process(self.owner)==start and self.gate.identity())
        user=self.call('shell','am','get-current-user');need(user==['0'])
        boot=self.call('shell','cat','/proc/sys/kernel/random/boot_id');need(len(boot)==1 and BOOT.fullmatch(boot[0]));return boot[0]
    def app_pid(self):
        lines=self.call('shell','pidof',APP);need(len(lines)==1 and PID.fullmatch(lines[0]));return lines[0]
    def execute(self):
        # Strictly failed initial READY from exact re-parsed prior instrument
        # trace. Nothing is read from a guest on unrelated/transport failures.
        eligible(self.work);start=self.process(self.owner);boot=self.same_guest(start);pid=self.app_pid()
        need(self.same_guest(start)==boot and self.app_pid()==pid)
        raw=self.readlog([str(self.adb),'-s',SERIAL,'logcat','--pid='+pid,'-d','-v','threadtime','-s','OfflineOfficeWeb:I','*:S'],self.work)
        need(self.same_guest(start)==boot and self.app_pid()==pid and self.process(self.owner)==start)
        pair=parse(raw,pid);need(valid_pair(*pair));return pair

def write_result(work,pair):
    need(valid_pair(*pair));p=work/'xlsx-ready-breadcrumb.json'
    with p.open('x') as f:json.dump({'state':pair[0],'failure':pair[1]},f);f.write('\n')
def report(work):
    eligible(work);p=work/'xlsx-ready-breadcrumb.json';pair=('UNAVAILABLE','UNAVAILABLE')
    if safe(p) and 0<p.stat().st_size<=256:
        data=json.loads(p.read_text());need(type(data) is dict and set(data)=={'state','failure'} and all(type(x) is str for x in data.values()));pair=(data['state'],data['failure']);need(valid_pair(*pair))
    print(f'- XLSX native breadcrumb (diagnostic only): {pair[0]} / {pair[1]}')
def main():
    try:
        need(__debug__ and len(sys.argv) in (3,5));mode=sys.argv[1];work=Path(sys.argv[2]);need(work.is_absolute() and work.is_dir() and not any(p.is_symlink() for p in (work,*work.parents)))
        if mode=='report' and len(sys.argv)==3:report(work);return 0
        need(mode=='capture' and len(sys.argv)==5)
        adb=Path(sys.argv[3]);owner=sys.argv[4]
        need(adb==Path(os.environ['ANDROID_HOME']).absolute()/'platform-tools/adb' and adb.is_file() and os.access(adb,os.X_OK) and not any(p.is_symlink() for p in (adb,*adb.parents)))
        need(Path(os.environ['ANDROID_AVD_HOME'])==work/'avd' and Path(os.environ['ANDROID_USER_HOME'])==work/'android-home' and Path(os.environ['HOME'])==work/'home' and PID.fullmatch(owner))
        eligible(work)
        try:pair=Capture(adb,work,int(owner)).execute()
        except Exception:pair=('UNAVAILABLE','UNAVAILABLE')
        write_result(work,pair);return 0
    except Exception:return 1
if __name__=='__main__':sys.exit(main())

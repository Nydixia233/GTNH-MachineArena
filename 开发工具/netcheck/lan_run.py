from pathlib import Path
import sys,os,subprocess,time,json,shutil,ctypes,hashlib,socket
from ctypes import wintypes
area=Path(__file__).resolve().parent.parent
project=area.parents[1]/'GTNH-MachineArena'
side,tag,version=sys.argv[1:4]
assert side in ('server','pilot','watch') and tag.isalnum()
root=area/'lan'/side
g=root/'game'
assert g.resolve()==g and g.is_dir() and not (root/'request.txt').exists()
run=root/tag
run.mkdir()
mods=g/'mods'
assert mods.resolve()==mods and not list(mods.glob('GTNH-MachineArena*.jar')) and not list(mods.glob('ArenaMeter*.jar'))
src=project/'build/libs'/('GTNH-MachineArena-'+version+'.jar')
probe=area/'netcheck/build/libs/ArenaMeter-1.jar'
assert src.is_file() and probe.is_file()
print(side,tag,version,'sha',hashlib.sha256(src.read_bytes()).hexdigest(),flush=True)
for f in (src,probe):
    with (run/f.name).open('xb') as out:out.write(f.read_bytes())
is_server=side=='server'
def launch():
    start=subprocess.STARTUPINFO()
    start.dwFlags |= subprocess.STARTF_USESHOWWINDOW
    start.wShowWindow = subprocess.SW_HIDE
    args=['java','-Dduel.meter=true','-Dduel.meter.file='+(run/'samples.csv').as_posix()]
    env=dict(os.environ)
    if is_server:
        props=(g/'server.properties').read_text('utf8')
        assert 'server-ip=127.0.0.1' in props and 'server-port=26393' in props and 'white-list=true' in props
        with socket.socket() as test:test.bind(('127.0.0.1',26393))
        jvm=json.loads((root/'jvm.json').read_text('utf8'))
        args+=['-Xms640m','-Xmx4608m','-XX:ActiveProcessorCount=4','-Dfml.readTimeout=240','-Duser.language=en','-Djava.awt.headless=true','-Djava.net.preferIPv4Stack=true',*jvm,'-jar','lwjgl3ify-forgePatches.jar','nogui']
    else:
        args+=['@'+str(root/'game.args')]
        env.update(ALSOFT_DRIVERS='null')
    with (run/'run.log').open('xb') as log:
        p=subprocess.Popen(args,cwd=g,startupinfo=start,env=env,creationflags=subprocess.CREATE_NO_WINDOW,
            stdin=subprocess.PIPE if is_server else subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT)
        (run/'pid').write_text(str(p.pid),encoding='ascii')
        print('2.9.3',side,p.pid,flush=True)
        api=ctypes.windll.user32
        @ctypes.WINFUNCTYPE(wintypes.BOOL,wintypes.HWND,wintypes.LPARAM)
        def hide(hwnd,param):
            owner=wintypes.DWORD()
            api.GetWindowThreadProcessId(hwnd,ctypes.byref(owner))
            if owner.value==p.pid and api.IsWindowVisible(hwnd):
                api.ShowWindowAsync(hwnd,0)
            return True
        request=root/'request.txt'
        count=0
        while p.poll() is None:
            if is_server:
                if request.is_file():
                    count+=1
                    target=run/('sent-%05d.txt'%count)
                    request.rename(target)
                    p.stdin.write(target.read_bytes()+b'\n')
                    p.stdin.flush()
            else:
                api.EnumWindows(hide,0)
            time.sleep(.14)
        print('Exited',side,p.returncode,flush=True)
        return p.returncode
try:
    for f in (src,probe): (run/f.name).rename(mods/f.name)
    rc=launch()
finally:
    for f in (src,probe):
        if (mods/f.name).is_file() and not (run/f.name).exists():
            (mods/f.name).rename(run/f.name)
sys.exit(rc)

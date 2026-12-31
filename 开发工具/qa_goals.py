from pathlib import Path
import ctypes
from ctypes import wintypes
import sys
import subprocess
import shutil
import time
import os
import uuid

area = Path(__file__).parent.resolve()
game=area/'client'
lib=Path('E:/Minecraft Mod/GTNH-MachineArena/build/libs')

import hashlib
version,tag=sys.argv[1:3]
assert tag.isalnum() and area==Path('E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293').resolve()
run=area/'milestones'/tag
run.mkdir()
mods=game/'mods'
assert mods.resolve()==mods
old=mods/'GTNH-MachineArena-0.4.0.jar'
new=mods/f'GTNH-MachineArena-{version}.jar'
assert old.stat().st_nlink==1 and not new.exists() and (lib/new.name).is_file()
assert not (area/'request.txt').exists() and not (area/'script.txt').exists()
assert not (area/('goals_'+tag+'.wav')).exists()
assert not (area/('goals_'+tag+'.ini')).exists()
assert old.read_bytes()==(lib.parents[1]/'交付'/'0.4.0'/old.name).read_bytes()
backup=run/old.name
staged=run/new.name
shutil.copyfile(lib/new.name,staged)
print('QA jar',hashlib.sha256(staged.read_bytes()).hexdigest(),flush=True)
def launch():
    start=subprocess.STARTUPINFO()
    start.dwFlags |= subprocess.STARTF_USESHOWWINDOW
    start.wShowWindow = subprocess.SW_HIDE
    sound_name='goals_'+tag
    wavepath = area/(sound_name+'.wav')
    config = area/(sound_name+'.ini')
    config.write_text("""[general]
    drivers = wave
    frequency = 48000
    channels = stereo
    sample-type = int16
    period_size = 512
    periods = 3

    [wave]
    file = E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/audiorun.wav""".replace("audiorun.wav",wavepath.name),encoding="ascii")
    audio_env=dict(os.environ,ALSOFT_DRIVERS='wave',ALSOFT_CONF=str(config),ARENA_CAPTURE=str(wavepath))
    (run/'capture.txt').write_text(wavepath.name,encoding='ascii')
    args=(area/'qa.args').read_text('utf8')
    args=args.replace('"-Xmx8g"', '"-Xmx6g"\n"-XX:ActiveProcessorCount=6"')
    test_args=run/'client.args'
    test_args.write_text(args,encoding='utf8')
    with (run/'run.log').open('xb') as log:
        p=subprocess.Popen(['java','@'+str(test_args)],cwd=game,startupinfo=start,env=audio_env,
            creationflags=subprocess.CREATE_NO_WINDOW,stdin=subprocess.DEVNULL,stdout=log,stderr=subprocess.STDOUT)
        (run/'client.pid').write_text(str(p.pid),encoding='ascii')
        print('Local 2.9.3 QA',p.pid,flush=True)
        api=ctypes.windll.user32
        @ctypes.WINFUNCTYPE(wintypes.BOOL,wintypes.HWND,wintypes.LPARAM)
        def hide(hwnd,param):
            owner=wintypes.DWORD()
            api.GetWindowThreadProcessId(hwnd,ctypes.byref(owner))
            if owner.value==p.pid and api.IsWindowVisible(hwnd):
                api.ShowWindowAsync(hwnd,0)
            return True
        while p.poll() is None:
            api.EnumWindows(hide,0)
            time.sleep(0.2)
        print('Exited',p.returncode,flush=True)
        return p.returncode

jmap=game/'journeymap/config/5.2/journeymap.core.config'
prior=run/'journeymap.original'
assert jmap.resolve()==jmap and jmap.stat().st_nlink==1
old.rename(backup)
try:
    jmap.rename(prior)
    with jmap.open('xb') as out:
        out.write(prior.read_bytes().replace(b'"mappingEnabled": true',b'"mappingEnabled": false'))
    for name in ('models.tsv','error.txt'):
        path=area/name
        if path.exists():
            assert path.resolve()==path and path.stat().st_nlink==1
            path.rename(run/('previous-'+name))
    staged.rename(new)
    if len(sys.argv)>3:
        commands = Path(sys.argv[3])
        assert commands.is_file()
        shutil.copyfile(commands,area/'script.txt')
    code=launch()
finally:
    if new.is_file():
        new.rename(staged)
    backup.rename(old)
    if prior.exists():
        if jmap.exists():
            jmap.rename(run/'journeymap.after')
        prior.rename(jmap)
    for name in ('models.tsv','error.txt'):
        path=area/name
        saved=run/('previous-'+name)
        if saved.exists():
            if path.exists():
                path.rename(run/name)
            saved.rename(path)
sys.exit(code)

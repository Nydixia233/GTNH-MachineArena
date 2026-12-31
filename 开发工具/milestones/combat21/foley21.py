"""2.1 factory sounds. Source is generated impulses, filtered air and motor vibration."""
from pathlib import Path
from collections import defaultdict
from scipy.signal import butter, sosfilt
import json, hashlib, subprocess, sys, numpy as np
from concurrent.futures import ThreadPoolExecutor

ff = Path('E:/Minecraft Mod/GTNH-MachineArena-Local/machine-arena-293/tools/ffmpeg-modern.exe')
out = Path(__file__).parent / 'foley21'
out.mkdir(exist_ok=True)
rate = 48000
rng = np.random.default_rng(293021)
assets = {}
registry = defaultdict(list)

def clock(duration):
    global t, p
    t = np.arange(round(duration * rate)) / rate
    p = t / duration

def noise(low, high):
    white = rng.normal(0, 1, len(t))
    spectrum = np.fft.rfft(white)
    bins = np.fft.rfftfreq(len(t), 1/rate)
    gain = 1/np.sqrt(1+(bins/high)**8) * (1-1/np.sqrt(1+(bins/low)**6))
    data = np.fft.irfft(spectrum*gain,n=len(t))
    return data/np.std(data)

def buzz(freq, wobble=0):
    phase = np.cumsum(np.full_like(t,freq) if np.isscalar(freq) else freq) * (np.pi*2/rate)
    return np.sin(phase+wobble*noise(12,100))

def cycle(freq):
    # Integer periods on this two-second bed eliminate clicks as the bearing turns.
    return np.sin(2*np.pi*freq*t)

def env(length,delay=0,rise=.0012):
    x = np.maximum(0,t-delay)
    return (1-np.exp(-x/rise))*np.exp(-x/length)

def ratchet(count,decay,stop):
    return sum(env(decay,delay)*rng.uniform(.55,1) for delay in rng.uniform(.001,stop,count))

def bell(f,time,delay=0):
    return (buzz(f,.045)*env(time,delay)+.48*buzz(f*2.17,.033)*env(.82*time,delay)
            +.31*buzz(f*3.47,.07)*env(.41*time,delay)+.28*buzz(f*6.21,.05)*env(.33*time,delay))

def body(f,sec,delay=0):
    drop=f+133*np.exp(-np.maximum(t-delay,0)*53)
    return env(sec,delay)*(.86*buzz(drop,.05)+.55*noise(f,3.7*f))

def register(key,y,db,loop=False):
    base='v21_'+key.replace('.','_')
    name=base+('_b' if registry[key] else '')
    assert name not in assets
    if not loop:
        y=sosfilt(butter(2,[44,14000],'band',fs=rate,output='sos'),y)
        y *= np.clip(t/.0013,0,1)*np.clip((t[-1]-t)/.032,0,1)
    level=np.std(y if loop else y[:rate//7])
    wave=.8*np.tanh(y*10**(db/20)/(.8*level))
    assets[name]=(wave.astype('<f4'),loop)
    registry[key].append(name)

clock(2)
for key,shaft,gear,impulse,air,shine in [
        ('hammer',61,129,3,530,840),('blade',122,326,16,1040,3740),
        ('frost',81,166,5,660,3100),('arc',49.5,100,2,360,1870),
        ('vortex',69,144.5,7,460,1190),('disc',135,291,13,630,2300),
        ('wire',92,203,8,860,2150),('laser',108,353,4,400,2450)]:
    pulse = (0.5+0.5*cycle(impulse))**6
    wobble = 0.86+0.11*cycle(.5)+0.03*cycle(4)
    motor = (.28*cycle(shaft)+.21*cycle(gear)+.07*cycle(gear*2+.5)
             + .38*noise(54,air)*(.47+.4*pulse)+.15*noise(air,shine)*(.35+pulse))
    if key=='arc': motor+=.11*noise(1800,4550)*(cycle(5.5)*.5+.5)**14+.2*cycle(149.5)
    if key=='vortex':motor+=.25*noise(216,1160)*(.6+.4*cycle(6.5))
    if key=='frost':motor+=.23*noise(910,4400)*(.55+.29*cycle(1))
    if key=='disc':motor+=.11*cycle(440.5)*(.77+.21*cycle(9))
    if key=='hammer':motor+=.4*noise(68,317)*pulse
    register(key+'.drive',motor*wobble,-19,True)

# Distinct attack mechanisms. Each joins the two existing impacts and the earlier launch.
for r in [1,.91]:
    clock(.31)
    register('hammer.move',.75*body(94*r,.047)+bell(297*r,.049,.032)+noise(450,2700)*env(.073,.048,.021)
            +noise(1190,4100)*env(.018,.125),-17)
    clock(.42)
    register('frost.move',noise(510,1950)*(.22+np.sin(np.pi*p)**2)
            +.55*noise(2350,6500)*(.53+.36*buzz(18*r))+bell(614*r,.06),-19.5)
    clock(.236)
    register('blade.move',(noise(955,5260)+.56*buzz((1035-852*p)*r,.47))*(.57+.25*buzz(110-52*p))
            *np.sin(np.pi*p)**1.5+bell(433*r,.046)+body(117*r,.051),-17.7)
    clock(.375)
    register('arc.move',.68*body(107*r,.089)+.39*bell(409*r,.08)
            +noise(1210,7400)*(.68*env(.032)+ratchet(9,.008,.178))+.35*buzz(286*r+880*np.exp(-t*29),.63)*env(.11),-17.8)
    clock(.365)
    register('vortex.move',.8*noise(119,538)*(.5+.3*buzz(16*r))*np.sin(np.pi*p**.69)
            +noise(620,2700)*ratchet(13,.017,.286)*.27+.55*bell(179*r,.079),-18.5)
    clock(.367)
    register('disc.move',.48*bell(536*r,.082)+.56*body(93*r,.049)
            +np.sin(np.pi*p)*(.69*noise(530,2010)+buzz(151+520*p**.64*r,.16)*.44),-17.9)
    clock(.303)
    register('wire.move',bell(539*r,.075)+noise(821,3590)*np.sin(np.pi*p**1.21)**2
            +.43*buzz(871*r-685*p,.08)*np.sin(np.pi*p)+noise(2160,7300)*env(.021,.196),-17.8)
    clock(.295)
    register('laser.move',bell(892*r,.061)+body(129*r,.045)
            +(.48*noise(2600,5400)+buzz(167+1978*r*np.exp(-t*33),.16))*env(.093),-18.2)
    clock(.37)
    register('case.heavy',body(76*r,.092)+.78*bell(198*r,.112)+.4*bell(604*r,.063,.032)
            +noise(880,3430)*env(.026,.009),-16.4)
    clock(.31)
    register('case.light',.6*body(148*r,.056)+bell(416*r,.063)+.42*bell(1007*r,.041,.018)
            +noise(1230,6300)*env(.036),-18)
    clock(.34)
    register('case.glass',bell(1737*r,.061)+.71*bell(992*r,.054,.011)
            +.5*noise(3150,9120)*ratchet(11,.008,.124)+.59*body(146*r,.056),-18.8)
    clock(.33)
    register('case.dash',(.74*noise(175,951)+.61*noise(970,5100))*np.sin(p*np.pi)**1.25
            +bell(378*r,.052)+.56*body(92*r,.041),-18.3)

clock(.56)
register('case.brace',body(90,.093)+.78*bell(178,.11,.05)+noise(492,2830)*env(.102,.054)
         +.55*bell(522,.054,.091),-15.6)
clock(.82)
register('case.shield',body(85,.154)+(.34*buzz(123+183*(1-np.exp(-t*13)))+
         .33*noise(318,1250))*(.21+.74*env(.29,.032,.017))+.6*bell(861,.171,.013),-16.9)
clock(.44)
register('case.block',.92*bell(329,.141)+.62*bell(208,.095,.024)+noise(1211,5440)*env(.025)
         +body(110,.087)+noise(260,1220)*env(.081,.011),-15.8)
clock(.39)
register('case.break',.65*bell(832,.078)+noise(230,838)*env(.13)+noise(952,6080)*ratchet(17,.009,.184)
         +.71*body(74,.071),-16)
clock(.60)
register('case.miss',.33*body(103,.12)+noise(277,1700)*env(.124)+.35*noise(930,4500)*ratchet(8,.013,.22),-18)
clock(.55)
register('case.spill',body(98,.131)+.51*bell(311,.081,.007)+noise(1190,4780)*ratchet(21,.014,.4),-18)
clock(.56)
register('case.boost',body(82,.164)+bell(269,.112,.062)+.8*noise(1270,5610)*env(.114,.065)+.59*bell(593,.083,.122),-16.6)

def encode(item):
    name,(wave,loop)=item
    file=out/(name+'.ogg')
    if not file.exists():
        subprocess.run([ff,'-v','error','-nostdin','-n','-f','f32le','-ar',str(rate),'-ac','1','-i','-',
            '-c:a','libvorbis','-q:a','6','-fflags','+bitexact',file],input=wave.tobytes(),check=True)
    data=np.frombuffer(subprocess.check_output([ff,'-v','error','-i',file,'-f','f32le','-']),'<f4')
    peak=np.max(abs(data))
    rms=20*np.log10(np.std(data))
    edge=abs(data[0]-data[-1])
    assert np.isfinite(data).all() and .05 < peak < .95 and -37<rms<-10,(name,peak,rms)
    if loop:
        assert abs(len(data)-len(wave))<255 and edge<.13,(name,len(data),edge)
    return f'{name},{len(data)/rate:.4f},{peak:.5f},{rms:.2f},{edge:.5f},'+hashlib.sha256(file.read_bytes()).hexdigest()
with ThreadPoolExecutor(max_workers=4) as pool:
    rows=list(pool.map(encode,assets.items()))
for path,content in [('verify.csv','file,seconds,peak,rms_dbfs,end_gap,sha256\n'+'\n'.join(rows)+'\n'),
                     ('events.json',json.dumps(dict(registry),indent=2))]:
    f=out/path
    if f.exists():assert f.read_text('utf8')==content
    else:f.write_text(content,encoding='utf8')
print('Original assets',len(rows),'events',len(registry))
print(*rows[:8],sep='\n')

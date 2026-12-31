from pathlib import Path
from collections import defaultdict
import re, sys

base = Path(__file__).resolve().parent
clock = defaultdict(dict)
states = defaultdict(lambda: defaultdict(set))
for line in (base/'whole21.txt').read_text('utf-8-sig').splitlines():
    row = tuple(map(int,line[2:].split()))
    key = line[0]
    tick = row[1]
    visible = row[1:6] + row[7:9] + row[13:15] + row[11:13] + row[-1:]
    clock[key].setdefault(tick, row)
    states[key][tick].add((visible, row[6]))

def check(name, log=None):
    tag, key = name[:-1], name[-1]
    if log is None:
        log = (base.parent/('combat21'+tag)/'run.log').read_text('utf-8',errors='ignore')
    needle = 'b21'+name+' '
    read = lambda pat: re.findall(re.escape('[ArenaQA] ')+pat+needle+r'(.*)',log)
    track = [tuple(map(int,r.split()[:9])) for r in read('track ')]
    records = [tuple(map(int,r.split())) for r in read('stateTick ')]
    if not track or not records:
        print(name,'no tracks yet')
        return {}
    p = clock[key]
    samples = states[key]
    first, last = track[0][0], track[-1][0]
    gaps = [(int(a),int(b)) for a,b in [r.split('-') for r in read('video gap ')] if first<=int(a)<last]
    errors = [r[0] for r in records if (r[:5]+r[6:],r[5]) not in samples.get(r[0],set())]
    bad_frames = [t for f,t,x,z,a,b,s,u,v in track if t not in p or p[t][2:6]+p[t][7:9]!=(x,z,a,b,u,v)]
    duplicate = [r[0] for r,t in zip(track,track[1:]) if r[0]>=t[0]]
    back = sum(r[1]>=t[1] for r,t in zip(track,track[1:]))
    tickset = {r[1] for r in track}
    end = max(row[-1] for row in p.values())
    skills = {tick for tick,row in p.items() if tick>=0 and tick in row[9:13]}
    missed = sorted(skills-tickset)
    maximum = max([2]+[b-a for a,b in gaps])
    complete = len(read('encoded '))==1 and 'code=0 ' in read('encoded ')[0]
    print(name,len(records),'observed,',len(track),'rendered,',len(p),'planned distinct ticks. start/end',first,last,track[0][1],track[-1][1],'KO',end in tickset,
          'errors',len(errors),errors[:4],len(bad_frames),bad_frames[:4],
          'overlap',duplicate[:10], 'back',back,'max gap',maximum,'>4',sum(b-a>4 for a,b in gaps),'missed special ticks',missed,'encoded',complete)
    return dict(id=name,observed=len(records),rendered=len(track),planned=len(p),start=first,last=last,end_tick=end,
                errors=len(errors),bad_frames=len(bad_frames),duplicate=len(duplicate),reverse=back,largest_gap=maximum,
                complete=complete,missing_special=missed,finish_tick_seen=end in tickset,first_tick=track[0][1],
                final_tick=track[-1][1],hp_a=track[-1][4],hp_b=track[-1][5])
if __name__=='__main__':
    for name in sys.argv[1:]:
        check(name)

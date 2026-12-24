#!/usr/bin/env python3
"""Extract curated IR code DB from Flipper-IRDB into compact JSON asset."""
import os, json, re, collections
ROOT="/tmp/Flipper-IRDB"
CATS={
 "TVs":"TV","SoundBars":"Soundbar","ACs":"AC","Fans":"Fan",
 "Cable_Boxes":"Cable Box","DVD_Players":"DVD","Blu-Ray":"Blu-ray",
 "Projectors":"Projector","Audio_and_Video_Receivers":"Receiver",
 "Streaming_Devices":"Streaming","Heaters":"Heater","LED_Lighting":"Light",
 "Speakers":"Speaker","Universal_TV_Remotes":"TV",
}
SUPPORTED={"NEC","NECext","Samsung32","SIRC","SIRC15","SIRC20","RC5","RC5X","RC6","Kaseikyo"}
def parse(path):
    buttons={}; cur={}
    def flush():
        if cur.get("name"):
            name=cur["name"].strip()
            if cur.get("type")=="parsed" and cur.get("protocol") in SUPPORTED:
                try:
                    addr=sum(int(b,16)<<(8*i) for i,b in enumerate(cur["address"].split()))
                    cmd=sum(int(b,16)<<(8*i) for i,b in enumerate(cur["command"].split()))
                    buttons[name]=[cur["protocol"],addr,cmd]
                except Exception: pass
            elif cur.get("type")=="raw" and cur.get("data"):
                try:
                    freq=int(cur.get("frequency","38000")); data=[int(x) for x in cur["data"].split()]
                    if 4<=len(data)<=700 and sum(data)<1900000:
                        buttons[name]=["RAW",freq,data]
                except Exception: pass
    for line in open(path,errors="ignore"):
        line=line.strip()
        if line=="#": flush(); cur={}; continue
        if ": " in line:
            k,v=line.split(": ",1); cur[k.strip()]=v.strip()
    flush()
    return buttons

remotes=[]; stats=collections.Counter()
for cat,typ in CATS.items():
    base=os.path.join(ROOT,cat)
    if not os.path.isdir(base): continue
    for dirpath,_,files in os.walk(base):
        for f in sorted(files):
            if not f.endswith(".ir"): continue
            path=os.path.join(dirpath,f)
            rel=os.path.relpath(path,base)
            parts=rel.split(os.sep)
            brand=parts[0] if len(parts)>1 else f.split("_")[0].split("-")[0]
            model=f[:-3].replace("_"," ").strip()
            buttons=parse(path)
            # must have power-ish or at least 3 buttons
            if len(buttons)<3: stats["skipped_few"]+=1; continue
            remotes.append({"brand":brand,"model":model,"type":typ,"buttons":buttons})
            stats[typ]+=1
# Dedupe identical brand+model+type keep most buttons
best={}
for r in remotes:
    k=(r["brand"].lower(),r["model"].lower(),r["type"])
    if k not in best or len(r["buttons"])>len(best[k]["buttons"]): best[k]=r
remotes=sorted(best.values(),key=lambda r:(r["type"],r["brand"].lower(),r["model"].lower()))
out=os.path.expanduser("~/workspace/ir-remote-app/assets/irdb.json")
os.makedirs(os.path.dirname(out),exist_ok=True)
json.dump({"source":"Flipper-IRDB (github.com/Lucaslhm/Flipper-IRDB)","remotes":remotes},open(out,"w"),separators=(",",":"))
print("remotes",len(remotes),dict(stats),"size",os.path.getsize(out))
brands=collections.Counter(r["brand"] for r in remotes)
print("brands",len(brands),"top",brands.most_common(15))
his=[r for r in remotes if r["brand"].lower()=="hisense"]
for r in his: print(r["type"],r["model"],list(r["buttons"])[:8])

# One-off authoring helper: turns the draft word list into the Appendix C spreadsheet.
import csv, sys
SRC = sys.argv[1]; OUT = sys.argv[2]
IPA = {'tʃ':'ch','dʒ':'j','k':'k','ɡ':'g','g':'g','t':'t','d':'d','f':'f','s':'s','ʃ':'sh','l':'l','r':'r','θ':'th',
       'p':'p','b':'b','m':'m','n':'n','ŋ':'ng','h':'h','w':'w','j':'y','v':'v','z':'z','ð':'dh','ʒ':'zh'}
VOW = set('aeiouæɑɒɔəɜɪʊʌɛɐː')
SC = set('ptkmnlw')
def segs(ipa):
    out=[]; i=0; s=ipa.replace(' ','')
    while i < len(s):
        two=s[i:i+2]
        if two in ('tʃ','dʒ'): out.append(('C',two)); i+=2; continue
        c=s[i]
        if c in 'ˈˌ.': out.append(('B',c)); i+=1; continue
        if c in IPA: out.append(('C',c))
        elif c in VOW: out.append(('V',c))
        i+=1
    return out
def derive(ipa):
    sg=[x for x in segs(ipa) if x[0]!='B']
    n=len(sg); tg=[]
    # initial cluster
    ic=0
    while ic<n and sg[ic][0]=='C': ic+=1
    fc=0
    while fc<n and sg[n-1-fc][0]=='C': fc+=1
    if ic==1: tg.append((IPA[sg[0][1]],'initial'))
    if ic==2 and sg[0][1]=='s' and sg[1][1] in SC: tg.append(('sclusters','initial'))
    if fc==1: tg.append((IPA[sg[-1][1]],'final'))
    for i in range(ic, n-fc):
        if sg[i][0]=='C': tg.append((IPA[sg[i][1]],'medial'))
    seen=[]; [seen.append(t) for t in tg if t not in seen]
    return seen
def syll(ipa):
    n=0; prev=False
    for k,c in segs(ipa):
        v = k=='V'
        if v and not prev: n+=1
        prev = v
    return max(n,1)
rows=[]; sents=[]
for i,line in enumerate(open(SRC,encoding='utf-8')):
    line=line.rstrip('\n')
    if not line: continue
    w,emo,ipa,art,cat,sent,flag=line.split('|')
    wid=f"W{i+1:04d}"; sid=f"S{i+1:04d}"
    tg=derive(ipa); sy=syll(ipa)
    rows.append([wid,'word',w,art,ipa,';'.join(f"{a}:{b}" for a,b in tg),sy,'4-5' if sy<=2 else '6-8',cat,emo,f"{wid}.m4a",sid,flag,'draft',''])
    sents.append([sid,'sentence',sent,'none','',';'.join(f"{a}:{b}" for a,b in tg),len(sent.split()),'4-5' if len(sent.split())<=6 else '6-8',cat,emo,f"{sid}.m4a",'','','draft',''])
with open(OUT,'w',newline='',encoding='utf-8') as f:
    wr=csv.writer(f)
    wr.writerow('item_id,type,text,article,ipa,targets,syllables,age_band,category,image_file,audio_file,sentence_ids,accent_flag,status,reviewer'.split(','))
    wr.writerows(rows+sents)
# coverage report
from collections import Counter
cov=Counter()
for r in rows:
    for t in r[5].split(';'):
        if t: cov[t]+=1
p1=['k','g','t','d','f','s','sh','ch','j','l','r','th']
for s in p1:
    print(s, *(f"{p}={cov[s+':'+p]}" for p in ['initial','medial','final']))
print('sclusters', cov['sclusters:initial'])

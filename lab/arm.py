import time,resource,json,numpy as np,cv2,demo,read as R,edit as E,doc
o={}
for n in ('prices','notice','letter'):
    b,ch,_=demo.make(n); r=[]
    for k in range(3):
        t=time.time(); p,M,v=R.flat(b,2600); t1=time.time(); c=R.clean(p); z=R.zones(c); t2=time.time(); q=[R.words(R.line(R.strip(c,x)[0])[0]) for x in z]; t3=time.time(); r.append((t1-t,t2-t1,t3-t2,len(z)))
    pg=E.Page(p); T=[]
    for a,nw in ch:
        x=E.find(pg,a); 
        if x: t=time.time(); E.compose(pg,x[0],{x[1]:nw}); T.append(time.time()-t)
    o[n]=dict(size=p.shape[:2],flat=round(r[-1][0],2),find=round(r[-1][1],2),read=round(r[-1][2],2),lines=r[-1][3],edits=[round(x,2) for x in T])
o['peak_mb']=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss//1024; json.dump(o,open('/tmp/o/arm.json','w'),indent=1); print(o)

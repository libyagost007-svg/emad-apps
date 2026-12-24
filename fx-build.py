# Our own shaders (written for Laqta). One source, two hosts: the Android GL effect and the preview page.
import json
HEAD='''precision highp float;
varying vec2 v; uniform sampler2D T; uniform vec2 R; uniform float t,k,b,p,m;float s;
float h1(float n){return fract(sin(n*127.1)*43758.5453);}
float h2(vec2 q){return fract(sin(dot(q,vec2(127.1,311.7)))*43758.5453);}
float ns(vec2 q){vec2 i=floor(q),f=fract(q);f=f*f*(3.-2.*f);return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y);}
vec2 mir(vec2 u){return abs(mod(u-1.,2.)-1.);}
vec3 X(vec2 u){return texture2D(T,mir(u)).rgb;}
float L(vec3 c){return dot(c,vec3(.299,.587,.114));}
vec2 rot(vec2 q,float a){float c=cos(a),d=sin(a);return vec2(c*q.x-d*q.y,d*q.x+c*q.y);}
vec2 asp(){return vec2(R.x/R.y,1.);}
'''
E_={}  # effects: vec3 fx(vec2 u)
def e(i,ar,src): E_[i]=dict(id=i,ar=ar,kind='effect',src=src)
e('beatshake','اهتزاز مع الإيقاع','vec3 fx(vec2 u){float a=b*k;vec2 d=vec2(h1(floor(t*24.))-.5,h1(floor(t*24.)+9.)-.5)*.09*a;u=(u-.5)*(1.-.09*a)+.5+d;vec2 o=d*.35;return vec3(X(u+o).r,X(u).g,X(u-o).b);}')
e('beatzoom','نبضة','vec3 fx(vec2 u){float a=b*k;vec2 q=u-.5;vec3 c=vec3(0);for(int i=0;i<8;i++)c+=X(q*(1.-.16*a-float(i)*.012*a)+.5);return c/8.*(1.+.18*a);}')
e('glitch','خلل رقمي','vec3 fx(vec2 u){float g=step(.45,h1(floor(t*9.)))*k;float y=floor(u.y*22.);float o=(h2(vec2(y,floor(t*14.)))-.5);o*=step(.72,abs(o)*2.)*.22*g;float d=.012*g;vec3 c=vec3(X(u+vec2(o+d,0)).r,X(u+vec2(o,0)).g,X(u+vec2(o-d,0)).b);return c+g*.06*step(.5,fract(u.y*R.y*.25))*.5;}')
e('rgb','انفصال الألوان','vec3 fx(vec2 u){vec2 d=(u-.5)*.045*k*(.7+.3*sin(t*3.));return vec3(X(u+d).r,X(u).g,X(u-d).b);}')
e('oldfilm','فيلم قديم','vec3 fx(vec2 u){float f=floor(t*16.);u.y+=(h1(f)-.5)*.008*k;vec3 c=X(u);float l=L(c);vec3 q=mix(c,vec3(l*1.08+.04,l*.92+.02,l*.7),k);q*=1.-.10*k*h1(f+3.);float g=h2(u*R*.5+f)-.5;q+=g*.16*k;float x=h1(floor(t*5.)+1.);q+=.35*k*smoothstep(.0018,0.,abs(u.x-x))*step(.4,h1(floor(t*7.)));vec2 z=vec2(h1(f+5.),h1(f+7.));q-=.6*k*smoothstep(.012,.004,length((u-z)*asp()))*step(.6,h1(f));float vg=smoothstep(.95,.35,length((u-.5)*vec2(1.1,1.)));return q*mix(1.,vg,k);}')
e('vhs','شريط فيديو','vec3 fx(vec2 u){float w=ns(vec2(u.y*9.,t*3.))-.5;float bar=smoothstep(.06,0.,abs(u.y-fract(-t*.13)));u.x+=(w*.012+bar*(h2(vec2(floor(u.y*200.),floor(t*30.)))-.5)*.08)*k;vec3 c=vec3(X(u+vec2(.007*k,0)).r,X(u).g,X(u-vec2(.007*k,0)).b);c=mix(c,vec3(L(c)),.25*k);c*=1.-.16*k*step(.5,fract(u.y*R.y/6.));return c+(h2(u*R+t)-.5)*.10*k+vec3(.02,0,.05)*k;}')
e('neon','نيون','vec3 fx(vec2 u){vec2 d=2./R*max(R.x/720.,1.);float a=L(X(u-vec2(d.x,0))),c=L(X(u+vec2(d.x,0))),e=L(X(u-vec2(0,d.y))),f=L(X(u+vec2(0,d.y)));float g=clamp(length(vec2(a-c,e-f))*4.2,0.,1.);vec3 n=.5+.5*cos(6.283*(u.y*.8+u.x*.4-t*.25+vec3(0,.33,.67)));vec3 o=X(u);return mix(o,o*.18+n*g*1.6,k);}')
e('mirror','مرآة','vec3 fx(vec2 u){vec2 q=u;q.x=u.x<.5?u.x:1.-u.x;q.x=mix(u.x,q.x+.12*sin(t*.8)*k,step(.02,k));return X(q);}')
e('kaleido','مشكال','vec3 fx(vec2 u){vec2 q=(u-.5)*asp();float r=length(q),a=atan(q.y,q.x)+t*.25;float w=6.283/6.;a=abs(mod(a,w)-w*.5);vec2 z=vec2(cos(a),sin(a))*r/asp()+.5;return mix(X(u),X(z),k);}')
e('glow','توهج ناعم','vec3 fx(vec2 u){vec3 c=X(u),g=vec3(0);float w=0.;for(int i=0;i<16;i++){float f=float(i);vec2 o=vec2(cos(f*2.4),sin(f*2.4))*sqrt(f+.5)*.0085;o.y*=R.x/R.y;vec3 x=X(u+o);g+=max(x-.35,0.)*1.5;w+=1.;}g/=w;return 1.-(1.-c)*(1.-g*k);}')
e('leak','تسرّب ضوء','vec3 fx(vec2 u){vec3 c=X(u);float a=ns(vec2(u.y*1.6+t*.35,t*.22)),d=ns(vec2(u.x*1.4-t*.28,t*.3+4.));vec3 w=vec3(1.,.42,.12)*pow(a,2.)*smoothstep(.85,.0,u.x)+vec3(1.,.2,.45)*pow(d,2.4)*smoothstep(.3,1.,u.x);return 1.-(1.-c)*(1.-w*1.1*k);}')
e('pixel','مربعات','vec3 fx(vec2 u){float n=mix(260.,26.,k*(.5+.5*sin(t*2.)));vec2 q=vec2(n,n*R.y/R.x);return X((floor(u*q)+.5)/q);}')
e('snow','ثلج','vec3 fx(vec2 u){vec3 c=X(u);float a=0.;for(int i=1;i<6;i++){float f=float(i);vec2 q=u*asp()*(3.+f*2.5);q.y+=t*(.9+.35*f)*(1.);q.x+=sin(t*.6+f)*.35;vec2 g=floor(q);float r=h2(g+f*17.);vec2 o=fract(q)-.5-(vec2(r,h2(g+3.))-.5)*.6;a+=smoothstep(.13,.02,length(o))*step(.62,r)*(1.1-f*.13);}return c+a*k*.9;}')
e('strobe','ومضات','vec3 fx(vec2 u){vec3 c=X(u);float f=b;return mix(c,mix(vec3(1),1.-c,.35),f*f*.75*k);}')
e('waves','أمواج','vec3 fx(vec2 u){u.x+=sin(u.y*14.+t*3.2)*.014*k;u.y+=cos(u.x*11.+t*2.6)*.011*k;return X(u);}')
e('dream','حلم','vec3 fx(vec2 u){vec2 q=u-.5;float r=length(q);vec3 c=vec3(0);for(int i=0;i<10;i++){float f=float(i)/10.;c+=X(q*(1.-f*.14*k*smoothstep(.1,.7,r))+.5);}c/=10.;c=mix(c,c*vec3(1.05,.96,1.1)+vec3(.05,.02,.07),k);return c;}')
F_={}
def f(i,ar,src): F_[i]=dict(id=i,ar=ar,kind='filter',src='vec3 fl(vec3 c){float l=L(c);'+src+'}vec3 fx(vec2 u){vec3 c=X(u);return mix(c,clamp(fl(c),0.,1.),k);}')
f('warm','دافئ','return c*vec3(1.12,1.02,.84)+vec3(.02,.005,-.01);')
f('cool','بارد','return c*vec3(.88,1.,1.14)+vec3(-.01,.0,.03);')
f('vivid','زاهٍ','c=mix(vec3(l),c,1.45);return (c-.5)*1.12+.51;')
f('mono','أبيض وأسود','return vec3((l-.5)*1.2+.5);')
f('cinema','سينمائي','vec3 a=mix(vec3(.0,.09,.12),vec3(.12,.04,-.05),smoothstep(.15,.8,l));c=(c-.5)*1.1+.5;return c+a;')
f('fade','باهت','c=mix(vec3(l),c,.75);return c*.82+vec3(.12,.11,.13);')
f('rose','وردي','return mix(c,vec3(1.,.62,.70),.16)*vec3(1.06,.98,1.02);')
f('night','ليلي','return pow(c,vec3(1.25))*vec3(.72,.85,1.18);')
f('gold','ذهبي','return mix(c,vec3(l)*vec3(1.22,.98,.62),.5)*1.04;')
f('clear','نقي','c=pow(c,vec3(.86));c=mix(vec3(l),c,1.12);return (c-.5)*1.06+.52;')
# transitions: each side is drawn alone (s=0 the clip going out, s=1 the clip coming in, laid on top); alpha in .a
T_={}
def tr(i,ar,src): T_[i]=dict(id=i,ar=ar,kind='transition',src='float E(float x){return x<.5?4.*x*x*x:1.-pow(-2.*x+2.,3.)*.5;}'+src)
tr('fade','تلاشٍ','vec4 tr(vec2 u){return vec4(X(u),s<.5?1.:smoothstep(0.,1.,p));}')
tr('zoom','اندفاع','vec4 tr(vec2 u){float q=E(p);float z=s<.5?1.-.75*q:1.+1.4*(1.-q);float w=sin(p*3.1416);vec3 c=vec3(0);for(int i=0;i<10;i++)c+=X((u-.5)*z*(1.-float(i)*.022*w)+.5);return vec4(c/10.,s<.5?1.:smoothstep(.42,.58,p));}')
tr('spin','دوران','vec4 tr(vec2 u){float q=E(p);float a=s<.5?-3.1416*q:3.1416*(1.-q);float w=sin(p*3.1416);vec3 c=vec3(0);for(int i=0;i<12;i++)c+=X(rot((u-.5)*asp(),a+float(i)*.035*w)*(1.-.25*w)/asp()+.5);return vec4(c/12.,s<.5?1.:step(.5,p));}')
tr('slide','انزلاق','vec4 tr(vec2 u){float q=E(p);if(s<.5)return vec4(X(u+vec2(q*.35,0))*(1.-.45*q),1.);float x=u.x-(1.-q);return vec4(X(vec2(x,u.y)),step(0.,x));}')
tr('whip','لفتة سريعة','vec4 tr(vec2 u){float q=E(p);float o=s<.5?q*1.6:(q-1.)*1.6;float w=sin(p*3.1416);vec3 c=vec3(0);for(int i=0;i<14;i++)c+=X(u+vec2(o+(float(i)/14.-.5)*.32*w,0));return vec4(c/14.,s<.5?1.:step(.5,p));}')
tr('flash','وميض','vec4 tr(vec2 u){float w=1.-abs(p-.5)*2.;w=w*w;return vec4(X((u-.5)*(1.-.06*w)+.5)+w*1.25,s<.5?1.:step(.5,p));}')
tr('blur','ضباب','vec4 tr(vec2 u){float w=sin(p*3.1416);vec3 c=vec3(0);for(int i=0;i<20;i++){float f=float(i);c+=X(u+vec2(cos(f*2.4),sin(f*2.4)*R.x/R.y)*sqrt(f)*.018*w);}return vec4(c/20.,s<.5?1.:smoothstep(.35,.65,p));}')
tr('circle','دائرة','vec4 tr(vec2 u){float r=length((u-.5)*asp()),m=E(p)*.75*length(asp());if(s<.5)return vec4(X((u-.5)*(1.-.15*p)+.5)*(1.-.4*p),1.);return vec4(X((u-.5)*(1.+.2*(1.-p))+.5)+.5*smoothstep(.03,0.,abs(r-m)),smoothstep(m,m-.008,r));}')
tr('glitch','خلل','vec4 tr(vec2 u){float w=sin(p*3.1416);float y=floor(u.y*18.),f=floor(p*14.);float o=(h2(vec2(y,f))-.5)*.5*w*step(.35,h2(vec2(y,f+3.)));float d=.03*w;vec3 c=vec3(X(u+vec2(o+d,0)).r,X(u+vec2(o,0)).g,X(u+vec2(o-d,0)).b);return vec4(c,s<.5?1.:step(h2(vec2(y,2.)),(p-.2)/.6));}')
tr('strips','شرائح','vec4 tr(vec2 u){float n=7.,i=floor(u.x*n);float q=E(clamp(p*1.6-i/n*.6,0.,1.));if(s<.5)return vec4(X(u)*(1.-.3*p),1.);float g=mod(i,2.)*2.-1.;float y=u.y+g*(1.-q);return vec4(X(vec2(u.x,y)),step(0.,y)*step(y,1.));}')
tr('page','طيّ الصفحة','vec4 tr(vec2 u){float q=E(p);if(s>.5){float x=1.-q*1.25;return vec4(X(u)*(.55+.45*smoothstep(0.,.35,u.x-x)),step(x,u.x-.0));}return vec4(X(u)*(1.-.15*q),1.);}')
tr('burn','احتراق','vec4 tr(vec2 u){float n=ns(u*asp()*5.)*.6+ns(u*asp()*14.)*.4;float m=p*1.3-.15;vec3 c=X(u);if(s<.5)return vec4(c,1.);float d=m-n;return vec4(c+vec3(1.,.45,.08)*2.2*smoothstep(.12,.0,d)*step(0.,d),step(0.,d)*step(.001,p));}')
for d in(E_,F_): 
    for x in d.values(): x['frag']=HEAD+x['src']+'\nvoid main(){gl_FragColor=vec4(clamp(fx(v),0.,1.),1.);}'
for x in T_.values(): x['frag']=HEAD+x['src']+'\nvoid main(){float o=1.;vec4 c;if(m<.5){s=0.;c=tr(v);}else if(m<1.5){s=1.;c=tr(v);o=c.a;}else if(m<2.5){s=1.;o=1.-tr(v).a;s=0.;c=tr(v);}else{s=1.;c=tr(v);}gl_FragColor=vec4(clamp(c.rgb,0.,1.),clamp(o,0.,1.));}'
allx=list(E_.values())+list(F_.values())+list(T_.values())
for x in allx: del x['src']
json.dump(allx,open('/home/claude/laqta-app/app/src/main/assets/fx.json','w'),ensure_ascii=False)
print(len(E_),len(F_),len(T_),len(allx))

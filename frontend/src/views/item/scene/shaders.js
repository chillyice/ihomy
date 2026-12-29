// WebGL 2。日照深度图与顶视深度图仅随模型和窗帘变化重算。
// 交互时降低分辨率并跳过环境遮蔽，手势结束后恢复软阴影与材质高频细节。
export const shCommon = `#version 300 es
precision highp float;
precision highp int;
uniform vec3 center,eye,right,up;
uniform vec2 viewport,shadowCenter;
uniform float span,depthScale,shadowExtent,day,pin,region;
uniform highp sampler2D profile;
vec4 infoAt(int zone,int col){return texelFetch(profile,ivec2(col,zone),0);}
uniform bool fast,verticalPass;
const vec2 slope=vec2(1.43,.585);
vec2 shadowUV(vec3 p){return (p.xy-shadowCenter+(verticalPass?vec2(0.):slope*p.z))/shadowExtent+.5;}
`

export const shVS = `layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 color;
layout(location=3) in float kind;
layout(location=4) in vec2 uv0;
layout(location=5) in float info;
uniform bool shadowPass;
out vec3 vPos,vNormal,vColor;
out vec2 uv;
flat out int surface;
flat out int key;
void main(){
 vPos=position;vNormal=normal;vColor=color;uv=uv0;surface=int(kind+.5);key=int(info+.5);
 if(surface==15){
    int zone=key%256;
    vPos.xy+=uv*infoAt(zone,1).x;
 }
 if(surface==15 && infoAt(key%256,10).y<.5){gl_Position=vec4(3.,3.,1.,1.);return;}
 if(shadowPass){
  gl_Position=vec4(shadowUV(vPos)*2.-1.,-vPos.z*.25,1.);
  if(surface==10||surface==14)gl_Position=vec4(3.,3.,1.,1.);
 }else{
  vec3 p=vPos-center;float z=dot(p,eye);
  gl_Position=vec4(vec2(dot(p,right),dot(p,up))*2./(span*vec2(1.,viewport.y/viewport.x)),-z/depthScale,1.-z/(depthScale*3.5));
 }
}
`

export const shFS = `in vec3 vPos,vNormal,vColor;
in vec2 uv;
flat in int surface;
flat in int key;
// The Android GLES translator can swap the locations of two separate outputs.
// Array elements occupy consecutive buffers, including on WebView 113.
layout(location=0) out vec4 surfaces[2];
uniform sampler2D shadowTex,noiseTex,skyTex;
const float PI=3.14159265;
float n(vec2 p){return textureLod(noiseTex,p/512.,0.).r-.5;}
float hsh(vec2 p){vec3 a=fract(vec3(p.xyx)*vec3(.1031,.1030,.0973));a+=dot(a,a.yzx+33.33);return fract((a.x+a.y)*a.z);}
float rnd(){return fract(52.982*.01*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715)))*100.);}
float sat(float v){return clamp(v,0.,1.);}
float oval(vec2 xy,vec2 scale){vec2 s=xy/scale;return exp(-dot(s,s));}
float stripe(float v,float radius){
 float w=max(.00001,fwidth(v)*.78);
 return min(1.,radius/w*1.6)*(1.-smoothstep(radius-w,radius+w,abs(fract(v+.5)-.5)));
}
float shade(vec3 p,float eta){
 vec2 uvz=shadowUV(p);
 if(min(uvz.x,uvz.y)<0.||max(uvz.x,uvz.y)>1.)return 0.;
 float z=p.z;
 float bias=.008+abs(dFdx(z))+abs(dFdy(z));
 float blocked=0.,blockDist=0.,count=0.;
 if(fast)return float(4.-8.*texture(shadowTex,uvz).r>z+bias);
 vec2 d=vec2(cos(eta),sin(eta));mat2 rot=mat2(-.73737,.67549,-.67549,-.73737);
 for(int j=0;j<7;j++){
  float t=float(j)/7.;
  float e=4.-8.*texture(shadowTex,uvz+d*t*.235/shadowExtent).r-z;
  if(e>bias+t*.127){blockDist+=e;count+=1.;}
  d=rot*d;
 }
 float blur=clamp(.008+.177*blockDist/max(count,1.),.013,.435);
 for(int i=0;i<20;i++){
  float t=sqrt((float(i)+.5)/20.);
  float e=4.-8.*texture(shadowTex,uvz+d*(t*blur/shadowExtent)).r-z;
  blocked+=float(e>bias+t*blur*.61);
  d=rot*d;
 }
 return blocked/20.;
}
float softShade(vec3 p,float eta){
 if(fast)return 0.;
 vec2 centerUv=(p.xy-shadowCenter)/shadowExtent+.5;
 mat2 rot=mat2(-.73737,.67549,-.67549,-.73737);
 vec2 d=vec2(cos(eta),sin(eta));float occ=0.;
 if(min(centerUv.x,centerUv.y)<0.||max(centerUv.x,centerUv.y)>1.)return 0.;
 for(int i=0;i<14;i++){
  float t=(float(i)+1.)/14.;float r=.015+.397*t*t;
  float delta=4.-8.*texture(skyTex,centerUv+d*(r/shadowExtent)).r-p.z;
  occ+=smoothstep(.015+r*.66,.057+r*.91,delta);
  d=rot*d;
 }
 return occ/14.;
}
float grain(vec2 p){
 vec2 a=p*vec2(1.2,5.6);float ring=n(a);
 float t=p.y+n(p*vec2(2.,6.))*.009+n(a*.45)*.045+ring*.014;
 float w=.036*sin(t*410.+ring*6.)*sat(1.23-fwidth(t)*57.);
 return .127*n(vec2(5.*p.x,124.*t))+.136*n(vec2(3.*p.x,35.*t))+.102*ring+w+.048*n(vec2(19.*p.x,319.*t));
}
void main(){
 vec3 N=normalize(vNormal);if(dot(N,eye)<-.0001)N=-N;
 vec3 p=vPos,C=vColor;int m=surface,zone=key%256,id=key/256;
 vec2 vuv=uv;float gloss=.012;
 float eta=rnd()*6.283;float noise=hsh(gl_FragCoord.xy)-.5;
 float rough=.0;
 if(m==1||m==5){
  if(m==5){
   float line=vuv.y/.192;float index=floor(line);
   vec2 pl=vec2(vuv.x/1.53+hsh(vec2(index*.465,8.)),line);
   float j=hsh(floor(pl)*vec2(1.27,5.46));
   C*=.96+.088*j;
   C*=1.-.195*stripe(pl.y,.008)-.15*stripe(pl.x,.0012);
   vuv+=vec2(index*.43,j*2.7);
  }
  if(m==1&&abs(N.z)<.55)vuv=vuv.yx;
  C*=1.+grain(vuv)*.625+.048*noise;gloss=.052;
 }else if(m==2||m==4||m==8||m==15){
  float cloth=n(uv*200.)*.071+noise*(m==8?.142:.084)+n(uv*73.)*.048;
  if(m==8)cloth+=n(uv*493.)*.127;
  if(m!=4)cloth+=.019*sin(uv.y*650.)*max(0.,1.-fwidth(uv.y)*83.);
  C*=1.+cloth+n(uv*8.)*.025;
  gloss=m==4?.077:.018;
 }else if(m==3||m==6){
  if(m==6&&id==0&&abs(p.z)<.016){
   vec2 pl=p.xy/.65;
   float t1=stripe(pl.x,.005),t2=stripe(pl.y,.005);
   C*=.98+hsh(floor(pl))*.038;
   C*=1.+max(t1,t2)*.177;
  }
  C*=1.+.037*noise+.018*n(uv*4.4)+.034*n(uv*157.);
  gloss=m==6?.051:.008;
 }else if(m==7){
  C=(1.+.09*noise+.22*max(0.,uv.y-.25)+.14*(uv.x-.5)+.1*exp(-abs(uv.x-.5)*53.))*C;gloss=.065;
 }else if(m==9){gloss=.28;}
 else if(m==10){C=mix(C,vec3(.95,.964,.922),.42);gloss=.18;}
 else if(m==12){gloss=.07;C+=vec3(.042)*smoothstep(.2,1.1,uv.y);}
 vec4 windowSpan=infoAt(zone,0),devices=infoAt(zone,1);
 float openAmt=devices.x,powerTV=devices.y;
 int count=int(infoAt(zone,10).x+.5);
 float level=0.;
 float gradient=sat(.5+(p.x-shadowCenter.x)*.038+(p.y-shadowCenter.y)*.016);
 float rim=sat(1.-dot(eye,N));
 float aoSky=.72+.28*N.z;
 vec3 L=normalize(vec3(-slope,1.));float ndl=max(0.,dot(N,L));
 float block=0.;if(day>.01)block=shade(p,eta);
 float topShade=softShade(p,eta);
 float sun=1.-block;
 vec3 ambient=vec3(1.,.945,.902)*(.829+.165*N.z-.082*N.x-.064*N.y)*(.993-.039*gradient);
 vec3 lamp=vec3(0.);
 for(int i=0;i<4;i++){
  if(i>=count)break;
  vec4 unit=infoAt(zone,2+i*2);
  vec3 tint=infoAt(zone,3+i*2).xyz;
  vec2 d=p.xy-unit.xy;
  vec3 ld=vec3(-d,unit.z-p.z);
  float nd=clamp(dot(N,normalize(ld)),0.,1.);
  float lit=(.244+.89*nd)*oval(d,vec2(1.69,1.46))*(.895+.3*sat(p.z));
  if(unit.z<1.7)lit=(.227+1.71*nd)*oval(d,vec2(.894,.693))+.025;
  lamp+=unit.w*tint*(.144+.926*lit)*(1.-topShade*.68);
  level=max(level,unit.w);
 }
 lamp/=1.+.23*max(0.,max(lamp.r,max(lamp.g,lamp.b))-1.);
 vec3 light;
 float lightshafts=0.;
 if(m==14){
  C*=1.+noise*.039;
  light=mix(vec3(.168,.229,.34),vec3(1.108,1.04,.959),day);
  light*=1.-block*.239-topShade*.178;
 }else{
  // 从标注窗洞的中心线投射日照，不依赖房名、朝向或编号。
  float width=length(windowSpan.zw);
  vec2 tangent=windowSpan.zw/max(.001,width);
  vec2 normal=vec2(-tangent.y,tangent.x);
  float across=dot(p.xy-windowSpan.xy,normal);
  float along=dot(p.xy-windowSpan.xy,tangent)-across*.41;
  float rayCenter=abs(along);
  float b=.04+abs(across)*.041;
  float lightbox=1.-smoothstep(width-b,width+b,rayCenter);
  float bars=.46+.54*smoothstep(0.,.018+b*.76,rayCenter);
  if(width>.01)lightshafts=sun*lightbox*bars*smoothstep(.03,.38,abs(across))*(1.-smoothstep(2.1,3.8,abs(across)))*openAmt;
  float sx=width>.01?.89+.11*openAmt:1.;
  vec3 diffuse=ambient*sx*(1.-topShade*.236)+vec3(1.,.876,.753)*(.266*sun*ndl+.017*sun+lightshafts*.645);
  if(width>.01)diffuse+=vec3(.136,.102,.076)*oval(vec2(across,along),vec2(1.6,1.36))*openAmt;
  if(m==1||m==5)diffuse*=vec3(1.007,.989,.96);
  vec3 dusk=vec3(.256,.305,.412)*aoSky*(1.-.44*topShade)+vec3(.024,.031,.042)*ndl;
  light=mix(dusk,diffuse,day)+lamp*mix(1.,.129,day);
  if(m==3&&id==0&&N.z>.93&&p.z>.86)light=mix(vec3(.259,.291,.391),vec3(1.018,.976,.936),day);
  if(m==3&&id==0&&N.z<.93)light=mix(light,vec3(.29,.301,.36),.13*(1.-day));
  light+=vec3(.141,.201,.283)*powerTV*oval(p.xy-devices.zw,vec2(1.,.59));
 }
 vec3 H=normalize(eye+L);
 float haar=pow(max(0.,dot(H,N)),m==9?45.:16.);
 vec3 sheen=vec3(gloss*(.29*rim*rim+.86*haar*day*sun));
 vec3 result=C*light+sheen;
 if(m==11)result+=vec3(.889,.516,.228)*level*(1.-day*.86);
 if(m==12||m==13){
  float bright=m==12?powerTV*float(distance(p.xy,devices.zw)<1.9):level*.49;
  vec3 pic=mix(vec3(.09,.236,.34),vec3(.363,.662,.75),clamp(uv.y-.39,0.,1.))+.082*cos(7.*uv.x+uv.y);
  result=mix(result,pic,bright);
 }
 if(m==10)result+=mix(vec3(.07,.099,.156),vec3(.24,.182,.123),day);
 if(pin>0.&&float(id)==pin){result=mix(result,vec3(1.,.641,.193),.43)+vec3(.115,.081,.013);}
 if(region>0.){
   if(float(zone)!=region && zone>0)result=mix(result,vec3(dot(result,vec3(.299,.587,.114))),.55)*.76;
   if(float(zone)==region&&pin<.5&&id==0&&p.z<.02)result=mix(result,vec3(.42,.82,.62),.38);
 }
 // Smooth photographic shoulder and a small black level.
 result=max(vec3(.0),result);
 vec3 high=max(result-.77,0.);
 result=min(result,vec3(.77))+high/(1.+high*3.42);
 surfaces[0]=vec4(result,1.);
 surfaces[1]=vec4(vec3(dot(right,N),dot(up,N),dot(eye,N))*.5+.5,float(zone)/255.);
}
`

export const shScreen = `out vec2 st;
void main(){
 vec2 V=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));
 st=V;gl_Position=vec4(2.*V-1.,0.,1.);
}
`

export const shAO = `in vec2 st;
out vec4 outColor;
uniform sampler2D depthTex,normalTex;
float readZ(vec2 v){float a=1.-2.*texture(depthTex,v).x;return depthScale*a/(1.+a/3.5);}
void main(){
 vec4 n=texture(normalTex,st);vec3 N=normalize(n.xyz*2.-1.);
 float z=readZ(st);
 float spp=span/viewport.x;
 float sum=0.;
 float theta=6.283185*fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
 vec2 d=vec2(cos(theta),sin(theta));
 mat2 R=mat2(-.73737,.67549,-.67549,-.73737);
 for(int j=0;j<35;j++){
  float t=(float(j)+.34)/35.;
  float radius=.011+.712*t*t;
  vec2 U=d*radius/spp;
  vec2 v=st+U/viewport;
  float dz=readZ(v)-z;
  vec3 D=vec3(U*spp,dz);
  float len2=dot(D,D);
  float cosa=max(0.,dot(N,D)*inversesqrt(len2+.0000001)-.087-.004*inversesqrt(.000001+len2));
  sum+=cosa*(1.-smoothstep(.15,1.52,len2))*(.62+.58*(1.-t));
  d=R*d;
 }
 float ao=clamp(1.-sum*(2.34/35.),.29,1.);
 outColor=vec4(ao,ao,ao,1.);
}
`

// 环境遮蔽只取决于视点和几何。照明变化复用已做过深度边缘滤波的结果。
export const shFilteredAO = `in vec2 st;
out vec4 outColor;
uniform sampler2D depthTex,aoTex;
void main(){
 vec2 pixel=1./viewport;
 float z=texture(depthTex,st).r;
 float total=0.,sa=0.;
 for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
  vec2 d=vec2(i,j);
  vec2 xy=st+d*pixel*1.029;
  float D=texture(depthTex,xy).r;
  float a=1./(1.+abs(z-D)*depthScale*68.);
  float w=a/(1.+dot(d,d)*.38);
  total+=w;sa+=texture(aoTex,xy).r*w;
 }
 float ao=clamp(sa/total,.28,1.);
 outColor=vec4(ao,ao,ao,1.);
}
`
export const shFinal = `in vec2 st;
out vec4 outColor;
uniform sampler2D img,aoTex;
vec3 toneMap(vec2 uv){return texture(img,uv).rgb;}
void main(){
 vec2 pixel=1./viewport;
 vec3 c=toneMap(st);
 if(fast){outColor=vec4(c,1.);return;}
 float ao=texture(aoTex,st).r;
 vec3 A=toneMap(st-vec2(pixel.x,0.)),B=toneMap(st+vec2(pixel.x,0.)),C=toneMap(st-vec2(0.,pixel.y)),D=toneMap(st+vec2(0.,pixel.y));
 float edge=length(A-B)+length(C-D);
 c=mix(c,(A+B+C+D)*.25,smoothstep(.103,.57,edge)*.375);
 c*=mix(vec3(1.),vec3(ao,ao*.972+.028,ao*.937+.063),.89);
 vec2 p=st-.5;
 c*=1.014-.119*dot(p,p);
 c+=vec3(.004,.002,.001);
 outColor=vec4(c,1.);
}
`

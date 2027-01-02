package com.yujian.ai.ui.recognition.v3

internal object PondShaders {
    const val bodyVertex="""
attribute vec4 source;
uniform mediump vec4 screen;
uniform mediump vec2 pass;
varying mediump vec2 local;
attribute vec4 shape;attribute vec3 bone;attribute vec3 angles;
   uniform mediump vec4 state,stroke;uniform mediump vec2 clock;
   varying mediump vec2 uv;varying mediump vec3 N;varying mediump vec3 pos;varying mediump float part;
   void main(){
     float u=shape.x,v=shape.y,r=shape.z;
     local=shape.xy;uv=source.xy;part=shape.w;
     float a=angles.x,b=angles.y,roll=angles.z;
     float k=state.x,phase=state.y,t=clock.x;
     float sa=sin(a),ca=cos(a),sr=sin(roll),cr=cos(roll);
     vec3 axial=vec3(ca*cos(b),sin(b),sa*cos(b)),side=vec3(-sa,0.,ca),down=cross(side,axial);
     vec3 right=side*cr-down*sr,up=down*cr+side*sr;
     float y=source.z;
     float q=source.w;
     float z=r*k;
     float gill=exp(-pow(abs((u-.196)*32.),2.))*smoothstep(.22,.54,v)*(1.-smoothstep(.59,.73,v));
     float breath=.5+.5*sin(t*4.9+.8);
     z*=1.+.085*breath*gill;
     y+=k*.010*(1.-smoothstep(.03,.125,u))*smoothstep(.34,.40,v)*(.5+.5*sin(t*4.9+1.4));
     float extension=0.;
     if(part>.5 && part<1.5){
       float edge=max(0.,.17-v);
       z+=edge*(.16*sin(phase-u*6.)+.12*stroke.x)*k;
       y+=edge*.16*stroke.z*k;
     }
     if(part>1.5 && part<2.5){
       float edge=max(0.,v-.71);
       z+=edge*(.11+.16*sin(phase-3.2))*k;
       extension+=edge*.086*(sin(phase-3.4)+.3)*k;
     }
     if(part>2.5){
       // Paired fins feather on recovery and fan out while braking.
       float f=sign(r),sweep=.5+.5*sin(t*5.6+f*.45+.32*sin(phase));
       float open=clamp(.31+.32*sweep+.25*(1.-stroke.z)+.22*f*stroke.x,.14,1.);
       float spread=(u-.5)*(.64+.18*open);
       float reach=v*abs(r)*(1.-.26*pow(abs(2.*u-1.),2.));
       extension=reach*cos(open*1.12-spread*.55);
       y=source.w+reach*(.49-spread*.97+.13*sin(t*5.6-v*1.6+f*.45));
       z=f*(.033+.048*smoothstep(0.,.34,v)+reach*sin(open*.95+spread*.65)*.84);
       q=.32;
     }
     vec3 P=bone+up*y+right*z+axial*extension;
     float tilt=state.w;
     float dep=P.z*cos(tilt)-P.y*sin(tilt);
     vec2 xy=vec2(P.x,P.y*cos(tilt)+P.z*sin(tilt))*state.z/(1.-.22*dep*k);
     float c=cos(screen.x),s=sin(screen.x);
     xy=mat2(c,s,-s,c)*xy+stroke.yw;
     if(screen.y<0.)xy.x=420.-xy.x;
     if(pass.x>1.5) {
       xy.y=pass.y-(xy.y-stroke.w)*.245;
       xy.x+=3.4*sin(t*3.+floor(xy.y*.65)*1.6);
     } else if(pass.x>.5) xy+=vec2(4.,10.+10.*k);
     gl_Position=vec4(xy.x/210.-1.,1.-2.*xy.y/screen.z,-dep,1.);
     N=normalize(up*q+right*(sign(r)*sqrt(max(0.,1.-q*q)))+axial*(smoothstep(.54,.9,u)*.36-.85*(1.-smoothstep(.01,.14,u))));
     pos=vec3(xy,dep);
   }
"""
    const val bodyFragment="""
varying mediump vec2 local;
precision mediump float; uniform vec4 screen; uniform vec2 pass;uniform sampler2D photo;uniform vec4 state,stroke;
    uniform vec3 sun,aqua;uniform vec2 clock;uniform float glint;
    varying vec2 uv;varying vec3 N;varying vec3 pos;varying float part;
    void main(){
     float t=clock.x,k=state.x;
     vec4 c=texture2D(photo,uv);
     if(any(lessThan(uv,vec2(0.)))||any(greaterThan(uv,vec2(1.))))discard;
     if(c.a<.015 || pos.y>screen.w)discard;
     c.rgb/=c.a;
     if (part>2.5)c.a*=k*(1.-smoothstep(.85,1.,local.y));
     if(pass.x>.5) {
       float alpha=c.a*k;
       if(pass.x>1.5)alpha*=.22*(1.-.62*clock.y)*(.68+.32*sin(3.1*pos.y));
       else {alpha*=.19-.11*clock.y;c.rgb=aqua*.52;}
       gl_FragColor=vec4(c.rgb*alpha,alpha);
       return;
     }
     vec2 p=pos.xy*.062;
     float a=sin(p.x*1.47+p.y*.76+t*1.65+1.45*sin(p.y*.9-t));
     float b=sin(p.x*.93-p.y*.67+t*.91+1.9*sin(.7*p.x-1.34*t));
     float net=pow(max(0.,1.-abs(a+b*.85)),6.)*.27+pow(max(0.,a),10.)*.14;
     float lit=clamp(dot(N,vec3(.28,-.82,.48)),0.,1.);
     float rim=pow(1.-min(1.,abs(N.z)),3.);
     vec3 body=c.rgb*(.77+.34*lit+.09*pos.z)+sun*(net*(.16+.88*lit)+rim*.079);
     float shoulder=smoothstep(.17,.28,local.x)*(1.-smoothstep(.48,.69,local.x));
     float beam=local.x+.24*local.y-.49-.028*sin(t*3.7);
     body+=sun*(glint*shoulder*exp(-beam*beam*47.)*.23*lit*c.a);
     float haze=.14+.21*clock.y-.09*pos.z;
     body=mix(body,aqua,haze);
     body+=sun*pow(max(0.,dot(N,vec3(.14,-.5,.85))),27.)*.11;
     for(int j=0;j<4;j++){
       float i=float(j);
       vec2 delta=local-vec2(.25+.16*i,.44+.09*sin(i*9.));
       body+=sun*pow(max(0.,sin(t*3.7-i*1.8)),12.)*.34*exp(-length(delta)*88.);
     }
     gl_FragColor=vec4(mix(c.rgb,body,k)*c.a,c.a);
   }
"""
    const val plateVertex="""
attribute vec2 point;
varying mediump vec2 uv;
void main(){
 uv=point*.5+.5;
 gl_Position=vec4(point.x,-point.y,0.,1.);
}
"""
    const val plateFragment="""
precision mediump float;
uniform sampler2D front,tall;
uniform vec4 viewData,water;
uniform vec3 sun;
varying vec2 uv;
void main(){
 float x=420.*uv.x,y=viewData.x*uv.y,h=viewData.y,d=viewData.z,t=viewData.w;
 if(y>h) discard;
 float k=water.x,cut=water.y;
 float wave=k*(2.1*sin(x*.035+t*1.58)+1.2*sin(t*2.15-x*.063));
 float row=y-wave*smoothstep(70.,95.,y)*(1.-smoothstep(135.,155.,y));
 vec3 color;
 if(cut==0.){
   float a=155.+12.*d,b=278.+269.*d;
   float fy=row<a?385.*(row/a):row<b?385.+720.*((row-a)/(b-a)):1105.+765.*((row-b)/(h-b));
   float fx=row<b?uv.x:(x+6.-water.z)/432.;
   color=texture2D(front,vec2(fx,fy/1870.)).rgb;
 }else{
   float sy=row<143.?.34*(row/143.):.34+.66*((row-143.)/(h-143.));
   color=texture2D(front,vec2(uv.x,sy)).rgb;
   if(d>0.){
     vec3 top=texture2D(front,vec2(uv.x,row/420.)).rgb;
     vec2 p=vec2(.5+(uv.x-.5)*(840./1620.)*1.5*(1.-cut),cut+(row-125.)/810.*(1.-cut));
     vec3 deep=mix(top,texture2D(tall,p).rgb,smoothstep(137.,245.,row));
     color=mix(color,deep,d);
   }
 }
 float wet=smoothstep(101.,158.,row);
 float light=0.;
 for(int i=0;i<5;i++){
    float j=float(i),beam=x-342.+j*45.+y*(.19+j*.076)+7.*sin(t*.47+j);
    light+=max(0.,1.-abs(beam)/(14.+.094*y));
 }
 // A sum of two unit waves factors into crossing families of
 // permanent zero lines. Break the glints along the moving light
 // shafts instead. Keep the surface displacement and source UV intact.
 float bend=sin(.045*x+.012*y+.73*t)+.55*cos(.022*x-.036*y-.49*t);
 float ripple=sin(.116*x+.087*y+2.9*bend-1.23*t+1.37*sin(.036*x+.071*y+.58*t));
 float gleam=smoothstep(.18,1.,ripple)*(.32+.68*smoothstep(-1.1,1.,bend));
 color+=sun*wet*k*(water.w*light+.049*gleam*(.79+.21*min(1.,light)))*(1.-smoothstep(150.,h,row));
 float fade=mix(1.-smoothstep(.71*h,h,y),1.,d);
 gl_FragColor=vec4(color*fade,fade);
}
"""
    const val sparkVertex="""
attribute vec4 point;
attribute vec4 style;
varying mediump vec2 local;
uniform vec2 screen;
varying mediump vec4 params;
void main(){
 local=style.zw; vec2 p=point.xy+local*point.z*.5;
 gl_Position=vec4(p.x/210.-1.,1.-2.*p.y/screen.x,0.,1.);
 params=vec4(point.w,style.x,style.y,point.z);
}
"""
    const val sparkFragment="""
precision mediump float;
varying vec4 params;
varying vec2 local;
void main(){
 vec2 p=local;
 p.y/=params.y;
 float r=length(p);
 float a=params.x*(params.z>0.?1.-smoothstep(0.,2.5,abs(r-.95)*params.w):pow(max(0.,1.-r),2.));
 gl_FragColor=vec4(vec3(.84,1.,.98)*a,a);
}
"""
}

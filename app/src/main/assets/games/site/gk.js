(function(){
var GK={};
var ac=null,muted=false;
try{muted=localStorage.getItem('gk_mute')==='1'}catch(e){}
function ctxAudio(){
  if(!ac){
    var AC=window.AudioContext||window.webkitAudioContext;
    if(!AC)return null;
    try{ac=new AC()}catch(e){return null}
  }
  if(ac&&ac.state==='suspended'){try{ac.resume()}catch(e){}}
  return ac;
}
function tone(freq,dur,type,vol,slide){
  if(muted)return;
  var c=ctxAudio();if(!c)return;
  var o=c.createOscillator(),g=c.createGain();
  o.type=type||'sine';
  o.frequency.setValueAtTime(freq,c.currentTime);
  if(slide)o.frequency.exponentialRampToValueAtTime(Math.max(30,slide),c.currentTime+dur);
  g.gain.setValueAtTime(0.0001,c.currentTime);
  g.gain.exponentialRampToValueAtTime(vol||0.16,c.currentTime+0.008);
  g.gain.exponentialRampToValueAtTime(0.0001,c.currentTime+dur);
  o.connect(g);g.connect(c.destination);
  o.start();o.stop(c.currentTime+dur+0.02);
}
function noise(dur,vol,hp){
  if(muted)return;
  var c=ctxAudio();if(!c)return;
  var len=Math.floor(c.sampleRate*dur),buf=c.createBuffer(1,len,c.sampleRate),d=buf.getChannelData(0);
  for(var i=0;i<len;i++){d[i]=(Math.random()*2-1)*(1-i/len)}
  var s=c.createBufferSource();s.buffer=buf;
  var f=c.createBiquadFilter();f.type='highpass';f.frequency.value=hp||420;
  var g=c.createGain();g.gain.value=vol||0.2;g.gain.exponentialRampToValueAtTime(0.0001,c.currentTime+dur);
  s.connect(f);f.connect(g);g.connect(c.destination);
  s.start();
}
GK.sfx=function(name){
  switch(name){
    case 'hit':tone(520,0.09,'square',0.11,300);break;
    case 'break':tone(760,0.12,'triangle',0.14,420);noise(0.08,0.1,900);break;
    case 'boom':noise(0.32,0.26,220);tone(120,0.3,'sawtooth',0.16,40);break;
    case 'pick':tone(880,0.08,'sine',0.13,1320);tone(1320,0.1,'sine',0.08,1600);break;
    case 'jump':tone(420,0.1,'sine',0.12,720);break;
    case 'bounce':tone(600,0.06,'triangle',0.1,900);break;
    case 'dash':noise(0.14,0.14,700);tone(300,0.16,'sawtooth',0.09,900);break;
    case 'hurt':tone(200,0.28,'sawtooth',0.16,60);noise(0.16,0.14,180);break;
    case 'life':tone(660,0.12,'sine',0.12,990);setTimeout(function(){tone(990,0.16,'sine',0.12,1320)},90);break;
    case 'wave':tone(320,0.18,'triangle',0.12,640);setTimeout(function(){tone(640,0.22,'triangle',0.1,960)},140);break;
    case 'ui':tone(680,0.05,'sine',0.09,760);break;
    case 'lose':tone(320,0.5,'sawtooth',0.14,90);noise(0.4,0.12,200);break;
    default:tone(560,0.07,'sine',0.1);
  }
};
GK.muted=function(v){if(v===undefined)return muted;muted=!!v;try{localStorage.setItem('gk_mute',muted?'1':'0')}catch(e){}return muted};
GK.toggleMute=function(){return GK.muted(!muted)};

var P=[];
GK.burst=function(x,y,n,opt){
  opt=opt||{};
  for(var i=0;i<n;i++){
    var a=opt.ang!==undefined?opt.ang+ (Math.random()-0.5)*(opt.spread||Math.PI*2) : Math.random()*Math.PI*2;
    var sp=(opt.sp||120)*(0.35+Math.random());
    P.push({x:x,y:y,vx:Math.cos(a)*sp,vy:Math.sin(a)*sp-(opt.up||0),life:opt.life||0.6,age:0,col:opt.col||'#7de3ff',r:opt.r||2.4,g:opt.g===undefined?260:opt.g});
  }
};
GK.stepParts=function(dt){
  for(var i=P.length-1;i>=0;i--){
    var p=P[i];p.age+=dt;
    if(p.age>=p.life){P.splice(i,1);continue}
    p.vy+=p.g*dt;p.x+=p.vx*dt;p.y+=p.vy*dt;p.vx*=0.995;
  }
};
GK.drawParts=function(c){
  for(var i=0;i<P.length;i++){
    var p=P[i],k=1-p.age/p.life;
    c.globalAlpha=Math.max(0,k);
    c.fillStyle=p.col;
    c.beginPath();c.arc(p.x,p.y,p.r*k+0.4,0,6.2832);c.fill();
  }
  c.globalAlpha=1;
};
GK.clearParts=function(){P.length=0};
GK.partCount=function(){return P.length};

var shT=0,shA=0,fx=0,fy=0;
GK.shake=function(amp,dur){shA=Math.max(shA,amp||6);shT=Math.max(shT,dur||0.25)};
GK.updShake=function(dt){
  if(shT>0){shT-=dt;fx=(Math.random()*2-1)*shA*(Math.max(0,shT)*2);fy=(Math.random()*2-1)*shA*(Math.max(0,shT)*2);if(shT<=0){fx=0;fy=0;shA=0}}
};
GK.shakeX=function(){return fx};
GK.shakeY=function(){return fy};

GK.paused=false;
GK.setupPause=function(o){
  o=o||{};
  var btn=o.btn?document.getElementById(o.btn):null;
  var ov=o.overlay?document.getElementById(o.overlay):null;
  function show(){
    GK.paused=true;
    if(ov){ov.classList.add('gkPause');ov.style.display=o.pausedDisplay||'flex'}
    if(btn)btn.textContent='继续';
  }
  function hide(){
    GK.paused=false;
    if(ov){ov.classList.remove('gkPause');if(o.hideOverlay!==false)ov.style.display='none'}
    if(btn)btn.textContent='暂停';
    if(o.onResume)o.onResume();
  }
  GK.pauseShow=show;GK.pauseHide=hide;
  GK.pauseToggle=function(){
    if(!o.canPause||!o.canPause())return;
    GK.sfx('ui');
    if(GK.paused)hide();else show();
  };
  if(btn)btn.addEventListener('click',function(){GK.pauseToggle()});
  window.addEventListener('keydown',function(e){
    if((e.key==='p'||e.key==='P'||e.key==='Escape')&&o.canPause&&o.canPause()){e.preventDefault();GK.pauseToggle()}
  });
  document.addEventListener('visibilitychange',function(){
    if(document.hidden&&o.canPause&&o.canPause())show();
  });
};

GK.clamp=function(v,a,b){return v<a?a:(v>b?b:v)};
GK.lerp=function(a,b,t){return a+(b-a)*t};
GK.rand=function(a,b){return a+Math.random()*(b-a)};
GK.pick=function(arr){return arr[Math.floor(Math.random()*arr.length)]};
GK.hsl=function(h,s,l,a){return 'hsla('+h+','+s+'%,'+l+'%,'+(a===undefined?1:a)+')'};

GK.fit=function(cv,cb){
  var st=cv.parentNode.getBoundingClientRect();
  var dpr=Math.min(2,window.devicePixelRatio||1);
  var w=Math.max(1,st.width),h=Math.max(1,st.height);
  cv.width=Math.round(w*dpr);cv.height=Math.round(h*dpr);
  var c=cv.getContext('2d');
  c.setTransform(dpr,0,0,dpr,0,0);
  if(cb)cb(w,h,dpr);
  return {w:w,h:h,dpr:dpr};
};
GK.pointer=function(el,cb){
  function pos(e){
    var r=el.getBoundingClientRect();
    var t=e.touches&&e.touches[0]?e.touches[0]:e;
    return {x:t.clientX-r.left,y:t.clientY-r.top};
  }
  var down=false;
  el.addEventListener('pointerdown',function(e){down=true;if(cb.down)cb.down(pos(e),e)});
  el.addEventListener('pointermove',function(e){if(down||cb.always)cb.move(pos(e),e)});
  el.addEventListener('pointerup',function(e){down=false;if(cb.up)cb.up(pos(e),e)});
  el.addEventListener('pointercancel',function(e){down=false;if(cb.up)cb.up(pos(e),e)});
};
GK.best=function(key){
  if(!window.KQRec)return 0;
  return window.KQRec.get(key).best;
};
GK.save=function(key,score,extra){
  if(!window.KQRec)return null;
  return window.KQRec.push(key,score,extra);
};
window.GK=GK;
})();

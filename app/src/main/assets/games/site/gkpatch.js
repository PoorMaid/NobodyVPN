(function(){
if(window.GKP)return;
var GKP={paused:false,pending:[]};
var raf=window.requestAnimationFrame?window.requestAnimationFrame.bind(window):null;
if(raf){
  window.requestAnimationFrame=function(cb){
    if(GKP.paused){GKP.pending.push(cb);return 0}
    return raf(function(t){
      if(GKP.paused){GKP.pending.push(cb);return}
      try{cb(t)}catch(e){console.error('[gk]',e)}
    });
  };
}
function audios(){return Array.prototype.slice.call(document.querySelectorAll('audio'))}
function pauseAll(){audios().forEach(function(a){if(!a.paused){a.dataset.gkp='1';a.pause()}})}
function resumeAll(){audios().forEach(function(a){if(a.dataset.gkp){delete a.dataset.gkp;try{a.play()}catch(e){}}})}
var muted=false;
try{muted=localStorage.getItem('gk_mute')==='1'}catch(e){}
function applyMute(){audios().forEach(function(a){a.muted=muted})}
function flush(){
  var q=GKP.pending.slice();
  GKP.pending.length=0;
  q.forEach(function(cb){window.requestAnimationFrame(cb)});
}
function build(){
  if(document.getElementById('gkpBar'))return;
  var top=document.querySelector('.top')||document.querySelector('header');
  var bar=document.createElement('button');
  bar.id='gkpBar';
  bar.type='button';
  bar.className='gkMute';
  bar.textContent='暂停';
  bar.style.cssText='padding:6px 10px;border-radius:9px;border:1px solid rgba(255,255,255,.16);background:rgba(255,255,255,.06);color:inherit;font-size:12px;cursor:pointer;white-space:nowrap;flex:0 0 auto';
  var mute=document.createElement('button');
  mute.id='gkpMute';
  mute.type='button';
  mute.className='gkMute';
  mute.textContent=muted?'静音':'音效';
  mute.style.cssText=bar.style.cssText;
  if(top){top.appendChild(mute);top.appendChild(bar)}
  else{
    var float='position:fixed;top:8px;right:8px;z-index:60;';
    mute.style.cssText+=float;bar.style.cssText+=float.replace('right:8px','right:70px');
    document.body.appendChild(mute);document.body.appendChild(bar);
  }
  var ov=document.createElement('div');
  ov.id='gkpOv';
  ov.style.cssText='position:absolute;inset:0;display:none;align-items:center;justify-content:center;flex-direction:column;gap:14px;background:rgba(6,8,18,.86);backdrop-filter:blur(6px);z-index:50;text-align:center;padding:20px';
  ov.innerHTML='<div style="font-size:22px;letter-spacing:4px;font-weight:800;color:#bfe9ff">已暂停</div><div style="font-size:12px;color:#8fa6c9">按 P / Esc 或点下面按钮继续</div><button type="button" id="gkpGo" style="padding:11px 26px;border:0;border-radius:12px;background:linear-gradient(100deg,#54f0b0,#7dd3fc);color:#04121a;font-weight:850;font-size:14px;cursor:pointer">继续</button>';
  var host=document.getElementById('stage')||document.querySelector('.wrap')||document.body;
  if(getComputedStyle(host).position==='static')host.style.position='relative';
  host.appendChild(ov);
  bar.onclick=function(){GKP.toggle()};
  mute.onclick=function(){
    muted=!muted;
    try{localStorage.setItem('gk_mute',muted?'1':'0')}catch(e){}
    applyMute();
    mute.textContent=muted?'静音':'音效';
  };
  document.getElementById('gkpGo').onclick=function(){GKP.toggle()};
  window.addEventListener('keydown',function(e){
    if(e.key==='p'||e.key==='P'||e.key==='Escape'){e.preventDefault();GKP.toggle()}
  });
  document.addEventListener('visibilitychange',function(){if(document.hidden&&!GKP.paused)GKP.toggle()});
  document.addEventListener('click',applyMute,{passive:true});
  applyMute();
}
GKP.toggle=function(){
  var ov=document.getElementById('gkpOv');
  var bar=document.getElementById('gkpBar');
  if(!ov)return;
  GKP.paused=!GKP.paused;
  if(GKP.paused){
    ov.style.display='flex';
    if(bar)bar.textContent='继续';
    pauseAll();
  }else{
    ov.style.display='none';
    if(bar)bar.textContent='暂停';
    resumeAll();
    flush();
  }
};
GKP.muted=function(){return muted};
GKP.on=function(){return document.getElementById('gkpBar')};
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',build);
else build();
window.GKP=GKP;
})();

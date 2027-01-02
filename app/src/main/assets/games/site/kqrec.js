(function(){
var NS='kq_rec_';
function num(v){v=Number(v);return isFinite(v)?v:0}
function get(k){
  var d={key:k,best:0,plays:0,total:0,last:0,extra:{},at:''};
  try{
    var r=JSON.parse(localStorage.getItem(NS+k)||'null');
    if(r&&typeof r==='object'){
      d.best=num(r.best);d.plays=num(r.plays);d.total=num(r.total);d.last=num(r.last);
      d.extra=(r.extra&&typeof r.extra==='object')?r.extra:{};d.at=r.at||'';
    }
  }catch(e){}
  return d;
}
function push(k,score,extra){
  var r=get(k),s=num(score);
  r.plays++;
  r.last=s;
  if(s>0)r.total+=s;
  if(s>r.best)r.best=s;
  if(extra&&typeof extra==='object'){
    Object.keys(extra).forEach(function(key){
      var v=num(extra[key]);
      if(v>num(r.extra[key]))r.extra[key]=v;
    });
  }
  var d=new Date();
  r.at=d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');
  try{localStorage.setItem(NS+k,JSON.stringify(r))}catch(e){}
  try{document.dispatchEvent(new CustomEvent('kqrec',{detail:r}))}catch(e){}
  return r;
}
function all(){
  var out=[],i,key;
  try{
    for(i=0;i<localStorage.length;i++){
      key=localStorage.key(i);
      if(key&&key.indexOf(NS)===0)out.push(get(key.slice(NS.length)));
    }
  }catch(e){}
  out.sort(function(a,b){return (b.at||'').localeCompare(a.at||'')||b.best-a.best});
  return out;
}
function clear(k){try{localStorage.removeItem(NS+k)}catch(e){}}
window.KQRec={get:get,push:push,all:all,clear:clear,num:num};
})();
